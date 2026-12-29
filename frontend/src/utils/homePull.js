export function opensMore(up, sideways, elapsed) {
  return up > Math.abs(sideways) * 1.25 && (up >= 56 || (up >= 28 && elapsed > 0 && elapsed <= 180))
}
