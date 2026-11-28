/**
 * Rounds half away from zero on plain doubles, exactly as the Kotlin shared domain does:
 * `scaled = |x| * 10^d; r = floor(scaled); if (scaled - r >= 0.5) r += 1; sign(x) * r / 10^d`.
 * Binary representation is not corrected, so `1.005` rounds to `1.0` on both platforms.
 */
export function roundHalfAwayFromZero(value: number, decimals: number): number {
  if (!Number.isFinite(value)) throw new RangeError(`cannot round ${value}`);
  const factor = 10 ** decimals;
  const scaled = Math.abs(value) * factor;
  let rounded = Math.floor(scaled);
  if (scaled - rounded >= 0.5) rounded += 1;
  const result = rounded / factor;
  return value < 0 && result !== 0 ? -result : result;
}
