/** Demo access is explicitly disabled in production builds. */
export function canShowDemo(development: boolean, search: string): boolean {
  return development && new URLSearchParams(search).get("demo") === "1";
}
