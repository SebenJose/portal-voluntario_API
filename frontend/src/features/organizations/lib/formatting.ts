// A API devolve a data de inscrição em ISO-8601 (UTC); a lista exibe no fuso do câmpus.
const registrationDateFormatter = new Intl.DateTimeFormat("pt-BR", {
  timeZone: "America/Sao_Paulo",
  dateStyle: "medium",
  timeStyle: "short",
});

export function formatRegistrationDate(value: string): string {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : registrationDateFormatter.format(date);
}
