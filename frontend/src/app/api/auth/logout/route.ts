import { NextRequest, NextResponse } from "next/server";

import { SESSION_COOKIE_NAME, getApiSession, revokeSessionToken } from "@/features/auth/services/session";
import { backendRequest } from "@/lib/server/backend";
import { applicationOrigin, requireMutationOrigin, securityErrorResponse } from "@/lib/server/request-security";

export async function POST(request: NextRequest) {
  try {
    requireMutationOrigin(request);
    const token = request.cookies.get(SESSION_COOKIE_NAME)?.value;
    const apiSession = await getApiSession(token);
    // Invalida também os tokens JWT na API; falha de rede não impede encerrar a sessão local.
    if (apiSession) await backendRequest("/auth/logout", { method: "POST" }, apiSession.accessToken).catch(() => undefined);
    await revokeSessionToken(token);
    const response = new NextResponse(null, { status: 204, headers: { "Cache-Control": "no-store" } });
    response.cookies.set(SESSION_COOKIE_NAME, "", {
      httpOnly: true,
      secure: new URL(applicationOrigin(request)).protocol === "https:",
      sameSite: "lax",
      path: "/",
      maxAge: 0,
      expires: new Date(0),
    });
    return response;
  } catch (error: unknown) {
    return securityErrorResponse(error, "Não foi possível encerrar a sessão. Tente novamente.");
  }
}
