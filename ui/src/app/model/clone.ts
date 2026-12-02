/** Deep copy of plain JSON data (the store holds only JSON-safe values). */
export function clone<T>(value: T): T {
  return JSON.parse(JSON.stringify(value)) as T;
}
