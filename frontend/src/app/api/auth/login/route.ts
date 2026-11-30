import { NextRequest, NextResponse } from "next/server";

import { backendRequest, apiLoginSchema } from "@/lib/server/backend";
import type { AuthUser } from "@/features/auth/schemas/session-schema";
import { authResponse } from "@/features/auth/services/auth-response";
import { createSessionToken, readApiRefreshCookie } from "@/features/auth/services/session";
import { loginRequestSchema } from "@/features/auth/schemas/session-schema";
import { limitAccountAttempts, limitAuthRequests, readAuthJson, RequestSecurityError, requireMutationOrigin, securityErrorResponse } from "@/lib/server/request-security";

export async function POST(request: NextRequest) {
  try {
    requireMutationOrigin(request);
    limitAuthRequests();
    const credentials = loginRequestSchema.safeParse(await readAuthJson(request));
    if (!credentials.success) {
      return NextResponse.json({ error: "Confira o e-mail e a senha informados." }, { status: 400, headers: { "Cache-Control": "no-store" } });
    }
    limitAccountAttempts(credentials.data.email);
    const response = await backendRequest("/auth/login", {
      method: "POST", body: JSON.stringify({ email: credentials.data.email, senha: credentials.data.password }),
    });
    const parsed = apiLoginSchema.safeParse(await response.json().catch(() => null));
    if (!parsed.success) throw new RequestSecurityError("A API retornou dados incompatíveis. Tente novamente.", 502);
    const result = parsed.data;
    const user: AuthUser = { id: String(result.usuario.id), name: result.usuario.nome, email: result.usuario.email,
      role: result.usuario.role === "ESTUDANTE" ? "volunteer" : result.usuario.role === "ADMINISTRADOR" ? "admin" : "organization" };
    // O refresh token da API fica guardado só no servidor; o navegador recebe apenas o cookie da sessão.
    const session = await createSessionToken(user, result.accessToken, result.expiresAt, readApiRefreshCookie(response.headers));
    return authResponse(request, user, session);
  } catch (error: unknown) {
    return securityErrorResponse(error, "O serviço de acesso está indisponível. Tente novamente.");
  }
}
