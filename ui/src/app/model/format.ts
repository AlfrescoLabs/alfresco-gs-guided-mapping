/** Number formats of the UI. The text keys add the words around the numbers. */

/** Exact index counts, grouped with commas: 662,413,027. */
export function formatIndexCount(value: number): string {
  return Math.round(value).toLocaleString('en-US');
}

/** Estimates with two significant digits and a scale word: 660 million, 1.2 billion, 870. */
export function formatEstimate(value: number): string {
  if (value === 0) {
    return '0';
  }
  const rounded = Number(value.toPrecision(2));
  const scales: [number, string][] = [
    [1e9, 'billion'],
    [1e6, 'million'],
    [1e3, 'thousand'],
  ];
  for (const [size, word] of scales) {
    if (rounded >= size) {
      const scaled = Number((rounded / size).toPrecision(2));
      return `${trim(scaled)} ${word}`;
    }
  }
  return trim(rounded);
}

function trim(value: number): string {
  return Number.isInteger(value) ? value.toFixed(0) : String(value);
}
