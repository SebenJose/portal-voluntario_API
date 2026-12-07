import type { Opportunity } from "@/features/opportunities/types";

// Mesma regra da API: inscrição e cancelamento só são aceitos antes do início da atividade.
export function hasEnrollmentClosed(opportunity: Pick<Opportunity, "startsAt">, now: Date = new Date()): boolean {
  return new Date(opportunity.startsAt).getTime() <= now.getTime();
}
