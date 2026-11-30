import "server-only";

import { randomUUID } from "node:crypto";
import { z } from "zod";
import { authUserSchema, sessionPayloadSchema, type AuthUser, type SessionPayload } from "@/features/auth/schemas/session-schema";
import { readLocalData, updateLocalData } from "@/lib/server/local-store";
import { apiLoginSchema, backendRequest } from "@/lib/server/backend";
import { RequestSecurityError } from "@/lib/server/request-security";

// accessExpiresAt e refreshToken ficam só no servidor; sessões antigas sem esses campos continuam válidas sem renovação.
const storedSessionSchema = sessionPayloadSchema.extend({
  user: authUserSchema,
  accessToken: z.string().min(1),
  accessExpiresAt: z.number().int().positive().optional(),
  refreshToken: z.string().min(1).optional(),
});
type StoredSession = z.infer<typeof storedSessionSchema>;
const storedSessionsSchema = z.array(storedSessionSchema);
const sessionsFile = "sessions.json";

export const SESSION_COOKIE_NAME = "portal_session";
export const SESSION_DURATION_SECONDS = 60 * 60 * 8;
/** Renova o access token quando faltar menos que isto para expirar. */
export const ACCESS_REFRESH_MARGIN_SECONDS = 60;
export const API_REFRESH_COOKIE_NAME = "refreshToken";

export type ApiRefreshToken = { value: string; expiresAt: Date };

/** Lê o refresh token que a API grava em Set-Cookie (HttpOnly) para guardá-lo apenas no servidor do frontend. */
export function readApiRefreshCookie(headers: Headers): ApiRefreshToken | null {
  for (const header of headers.getSetCookie()) {
    const [pair, ...attributes] = header.split(";").map((part) => part.trim());
    const separator = pair.indexOf("=");
    if (separator < 0 || pair.slice(0, separator) !== API_REFRESH_COOKIE_NAME) continue;
    const value = pair.slice(separator + 1);
    const maxAge = attributes.map((attribute) => /^max-age=(-?\d+)$/iu.exec(attribute)).find(Boolean);
    if (!value || !maxAge || Number(maxAge[1]) <= 0) return null;
    return { value, expiresAt: new Date(Date.now() + Number(maxAge[1]) * 1000) };
  }
  return null;
}

function getSigningKey(): Promise<CryptoKey> {
  const secret = process.env.SESSION_SECRET;
  if (!secret || secret.length < 32) {
    throw new Error("SESSION_SECRET must be configured with at least 32 characters.");
  }

  return crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign", "verify"],
  );
}

function encodeBase64Url(value: Uint8Array): string {
  let binary = "";
  for (const byte of value) binary += String.fromCharCode(byte);
  return btoa(binary).replaceAll("+", "-").replaceAll("/", "_").replace(/=+$/u, "");
}

function decodeBase64Url(value: string): Uint8Array | null {
  if (!/^[A-Za-z0-9_-]+$/u.test(value)) return null;
  const base64 = value.replaceAll("-", "+").replaceAll("_", "/");
  try {
    const binary = atob(base64 + "=".repeat((4 - (base64.length % 4)) % 4));
    return Uint8Array.from(binary, (character) => character.charCodeAt(0));
  } catch {
    return null;
  }
}

function encodeText(value: string): string {
  return encodeBase64Url(new TextEncoder().encode(value));
}

function toArrayBuffer(bytes: Uint8Array): ArrayBuffer {
  const buffer = new ArrayBuffer(bytes.byteLength);
  new Uint8Array(buffer).set(bytes);
  return buffer;
}

/**
 * Cria a sessão do navegador. Com refresh token a sessão dura até SESSION_DURATION_SECONDS (o access token
 * curto é renovado em segundo plano); sem ele, termina junto com o access token.
 */
export async function createSessionToken(user: AuthUser, accessToken: string, apiExpiresAt: string,
  refresh?: ApiRefreshToken | null): Promise<{ token: string; expiresAt: Date }> {
  const issuedAt = Math.floor(Date.now() / 1000);
  const accessExpiresAt = Math.floor(new Date(apiExpiresAt).getTime() / 1000);
  if (!(accessExpiresAt > issuedAt)) throw new Error("Expired API token");
  const limit = refresh ? Math.floor(refresh.expiresAt.getTime() / 1000) : accessExpiresAt;
  const expiresAtSeconds = Math.min(issuedAt + SESSION_DURATION_SECONDS, limit);
  if (expiresAtSeconds <= issuedAt) throw new Error("Expired API token");
  const payload: SessionPayload = {
    sessionId: randomUUID(),
    issuedAt,
    expiresAt: expiresAtSeconds,
  };
  const validatedPayload = sessionPayloadSchema.parse(payload);
  const encodedPayload = encodeText(JSON.stringify(validatedPayload));
  const signature = await crypto.subtle.sign("HMAC", await getSigningKey(), new TextEncoder().encode(encodedPayload));

  updateLocalData(sessionsFile, storedSessionsSchema, [], (sessions) => [
    ...sessions.filter((session) => session.expiresAt > issuedAt),
    { ...validatedPayload, user, accessToken, accessExpiresAt, ...(refresh ? { refreshToken: refresh.value } : {}) },
  ]);

  return {
    token: `${encodedPayload}.${encodeBase64Url(new Uint8Array(signature))}`,
    expiresAt: new Date(expiresAtSeconds * 1000),
  };
}

async function readSignedSession(token: string | undefined): Promise<SessionPayload | null> {
  if (!token || token.length > 2048) return null;
  const [encodedPayload, encodedSignature, extraPart] = token.split(".");
  if (!encodedPayload || !encodedSignature || extraPart !== undefined) return null;

  const signature = decodeBase64Url(encodedSignature);
  const payloadBytes = decodeBase64Url(encodedPayload);
  if (!signature || !payloadBytes) return null;

  try {
    const validSignature = await crypto.subtle.verify(
      "HMAC",
      await getSigningKey(),
      toArrayBuffer(signature),
      toArrayBuffer(new TextEncoder().encode(encodedPayload)),
    );
    if (!validSignature) return null;

    const payloadText = new TextDecoder("utf-8", { fatal: true }).decode(payloadBytes);
    const payloadResult = sessionPayloadSchema.safeParse(JSON.parse(payloadText));
    if (!payloadResult.success) return null;

    const currentTime = Math.floor(Date.now() / 1000);
    if (payloadResult.data.expiresAt <= currentTime || payloadResult.data.issuedAt > currentTime) return null;
    return payloadResult.data;
  } catch {
    return null;
  }
}

/**
 * Sessão da API para o cookie do navegador. Se o access token estiver para expirar e houver refresh token,
 * renova antes de devolver, então todo código do servidor sempre recebe um token válido.
 */
export async function getApiSession(token: string | undefined): Promise<StoredSession | null> {
  const payload = await readSignedSession(token);
  if (!payload) return null;
  const stored = readLocalData(sessionsFile, storedSessionsSchema, []).find((item) =>
    item.sessionId === payload.sessionId && item.issuedAt === payload.issuedAt && item.expiresAt === payload.expiresAt,
  ) ?? null;
  if (!stored?.refreshToken || !stored.accessExpiresAt) return stored;
  if (stored.accessExpiresAt - Math.floor(Date.now() / 1000) > ACCESS_REFRESH_MARGIN_SECONDS) return stored;
  return refreshApiSession(stored);
}

// A API trata a reapresentação de um refresh token já trocado como roubo e encerra todas as sessões.
// Por isso, renovações simultâneas da mesma sessão compartilham uma única chamada (um processo Node).
const refreshing = new Map<string, Promise<StoredSession | null>>();

function refreshApiSession(stored: StoredSession): Promise<StoredSession | null> {
  const current = refreshing.get(stored.sessionId);
  if (current) return current;
  const pending = renewWithApi(stored).finally(() => refreshing.delete(stored.sessionId));
  refreshing.set(stored.sessionId, pending);
  return pending;
}

async function renewWithApi(stored: StoredSession): Promise<StoredSession | null> {
  let response: Response;
  try {
    response = await backendRequest("/auth/refresh", { method: "POST", headers: { Cookie: `${API_REFRESH_COOKIE_NAME}=${stored.refreshToken}` } });
  } catch (error: unknown) {
    if (error instanceof RequestSecurityError && error.status === 401) {
      removeSession(stored.sessionId);
      return null;
    }
    // API indisponível: mantém a sessão; a próxima requisição tenta renovar de novo.
    return stored.accessExpiresAt && stored.accessExpiresAt > Math.floor(Date.now() / 1000) ? stored : null;
  }
  const body = apiLoginSchema.safeParse(await response.json().catch(() => null));
  const refresh = readApiRefreshCookie(response.headers);
  if (!body.success || !refresh) {
    removeSession(stored.sessionId);
    return null;
  }
  const renewed: StoredSession = {
    ...stored,
    accessToken: body.data.accessToken,
    accessExpiresAt: Math.floor(new Date(body.data.expiresAt).getTime() / 1000),
    refreshToken: refresh.value,
  };
  updateLocalData(sessionsFile, storedSessionsSchema, [], (sessions) =>
    sessions.map((session) => session.sessionId === stored.sessionId ? renewed : session),
  );
  return renewed;
}

function removeSession(sessionId: string): void {
  updateLocalData(sessionsFile, storedSessionsSchema, [], (sessions) =>
    sessions.filter((session) => session.sessionId !== sessionId));
}

export async function verifySessionToken(token: string | undefined): Promise<AuthUser | null> {
  return (await getApiSession(token))?.user ?? null;
}

export async function revokeSessionToken(token: string | undefined): Promise<void> {
  const payload = await readSignedSession(token);
  if (!payload) return;
  updateLocalData(sessionsFile, storedSessionsSchema, [], (sessions) =>
    sessions.filter((session) => session.sessionId !== payload.sessionId && session.expiresAt > Math.floor(Date.now() / 1000)),
  );
}

export function revokeUserSessions(userId: string): void {
  updateLocalData(sessionsFile, storedSessionsSchema, [], (sessions) =>
    sessions.filter((session) => session.user.id !== userId && session.expiresAt > Math.floor(Date.now() / 1000)),
  );
}
