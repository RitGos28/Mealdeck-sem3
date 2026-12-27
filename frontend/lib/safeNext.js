const HERE = "https://mealdeck.invalid";

// Where to go after login: only a path on this site, so ?next= can't bounce
// someone to another one. Browsers read "/\\evil.com", "/<tab>/evil.com" and
// "/.//evil.com" as other sites too, so let URL work out what the value
// really means and check the result, not just how it starts.
export function safeNext(value) {
  if (typeof value !== "string" || !value.startsWith("/")) return "/";
  let url;
  try {
    url = new URL(value, HERE);
  } catch {
    return "/";
  }
  const path = url.pathname + url.search + url.hash;
  return url.origin === HERE && !path.startsWith("//") ? path : "/";
}
