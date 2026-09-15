/** Keep spreadsheet applications from interpreting exported person data as formulas. */
export function csvCell(value: string): string {
  const safe = /^\s*[=+\-@]/u.test(value)
    ? `'${value}`
    : value;
  return `"${safe.replaceAll('"', '""')}"`;
}
