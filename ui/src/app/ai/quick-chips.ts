import { groupKey } from '../model/group-names';
import { Entry, Group } from '../model/mapping';

export interface Chip {
  textKey: string;
  params: Record<string, string>;
  /** "suggest" calls the suggest endpoint; "chat" sends the chip text as the message. */
  kind: 'suggest' | 'chat';
  /** When set, the chip is disabled and this text says why. */
  disabledKey?: string;
}

const SPLIT_PROPERTIES = ['country', 'region'];

/**
 * The quick chips: "Suggest more mappings" and "Explain the flags" always, and "Split <targets> by
 * <property>" for the first mapping with a country or region row. "Suggest more mappings" only adds, for
 * the ticked groups that have no mapping; it is disabled when there is none.
 */
export function quickChips(entries: Entry[], groups: Group[]): Chip[] {
  const mapped = new Set(entries.map((entry) => groupKey(entry.mapping.targetContentType)));
  const open = groups.some((group) => group.ticked && !mapped.has(groupKey(group.name)));
  const chips: Chip[] = [
    { textKey: 'ai.chip.more', params: {}, kind: 'suggest', ...(open ? {} : { disabledKey: 'ai.chip.more.empty' }) },
  ];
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
  chips.push({ textKey: 'ai.chip.explain', params: {}, kind: 'chat' });
  return chips;
}
