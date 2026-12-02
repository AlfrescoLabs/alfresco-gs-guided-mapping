import { TargetType } from '../model/api';
import { Entry } from '../model/mapping';

export interface Chip {
  textKey: string;
  params: Record<string, string>;
  /** "suggest" calls the suggest endpoint; "chat" sends the chip text as the message. */
  kind: 'suggest' | 'chat';
}

const SPLIT_PROPERTIES = ['country', 'region'];

/**
 * The quick chips: "Suggest more mappings" and "Explain the flags" always; then "Split <targets> by
 * <property>" for the first mapping with a country or region row, and "Add <property> to <targets>" for the
 * first mapping that misses a property its target type lists.
 */
export function quickChips(entries: Entry[], targets: TargetType[]): Chip[] {
  const chips: Chip[] = [{ textKey: 'ai.chip.more', params: {}, kind: 'suggest' }];
  const plural = (name: string) => name.toLowerCase() + 's';
  for (const entry of entries) {
    const row = entry.mapping.properties.find(
      (item) => !item.generated && SPLIT_PROPERTIES.includes(item.targetProperty.toLowerCase()),
    );
    if (row) {
      chips.push({
        textKey: 'ai.chip.split',
        params: { targetPlural: plural(entry.mapping.targetContentType), property: row.targetProperty.toLowerCase() },
        kind: 'chat',
      });
      break;
    }
  }
  for (const entry of entries) {
    const target = targets.find((item) => item.name === entry.mapping.targetContentType);
    if (!target) {
      continue;
    }
    const mapped = new Set(entry.mapping.properties.map((row) => row.targetProperty));
    const missing = target.properties.find((property) => !mapped.has(property.name));
    if (missing) {
      chips.push({
        textKey: 'ai.chip.add',
        params: { property: (missing.title || missing.name).toLowerCase(), targetPlural: plural(target.name) },
        kind: 'chat',
      });
      break;
    }
  }
  chips.push({ textKey: 'ai.chip.explain', params: {}, kind: 'chat' });
  return chips;
}
