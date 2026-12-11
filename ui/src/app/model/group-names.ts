import { Group, Source, sourceKey } from './mapping';
import { normaliseName } from './name-normaliser';

/** The longest group name (the export schema allows the same). */
export const MAX_GROUP_NAME = 100;

/**
 * The key of a group name. Two names are the same group when their keys are equal, as GroupNames.java:
 * case, separators, camel case, QName prefixes and simple plurals are ignored.
 */
export function groupKey(name: string | null | undefined): string {
  return normaliseName(name);
}

export function sameGroup(a: string, b: string): boolean {
  return groupKey(a) === groupKey(b);
}

/** Trimmed, 1 to 100 characters, at least one Unicode letter or digit, and a key that is not empty. */
export function validGroupName(name: string): boolean {
  if (!name || name.length > MAX_GROUP_NAME || name !== name.trim()) {
    return false;
  }
  return /[\p{L}\p{Nd}]/u.test(name) && groupKey(name) !== '';
}

/** Trims, cuts to 100 characters and trims again. The result can still be not valid. */
export function cleanGroupName(name: string | null | undefined): string {
  let text = (name ?? '').trim();
  if (text.length > MAX_GROUP_NAME) {
    text = text.substring(0, MAX_GROUP_NAME).trim();
  }
  return text;
}

export function findGroup(groups: Group[], name: string): Group | undefined {
  const key = groupKey(name);
  return groups.find((group) => groupKey(group.name) === key);
}

/** The order of the "Choose what to map" list and of new cards: user groups, AI groups, then rule groups. */
export function listOrder(groups: Group[]): Group[] {
  const rank = (group: Group) => (group.origin === 'user' ? 0 : group.origin === 'ai' ? 1 : 2);
  return groups
    .map((group, index) => ({ group, index }))
    .sort((a, b) => rank(a.group) - rank(b.group) || a.index - b.index)
    .map((item) => item.group);
}

/** The sources of {@code extra} that {@code sources} does not have yet. */
export function addSources(sources: Source[], extra: Source[]): Source[] {
  const known = new Set(sources.map(sourceKey));
  return [...sources, ...extra.filter((source) => !known.has(sourceKey(source)))];
}

/**
 * The groups after a rule result: unticked rule and AI groups are replaced; ticked groups and user groups
 * stay. A new rule group with the name of a kept group adds its sources to it.
 */
export function mergeRuleGroups(current: Group[], rules: Group[]): Group[] {
  const kept = current.filter((group) => group.ticked || group.origin === 'user');
  const placed = new Set<Group>();
  const result: Group[] = [];
  for (const rule of rules) {
    const existing = findGroup(kept, rule.name);
    if (existing) {
      if (!placed.has(existing)) {
        placed.add(existing);
        result.push({ ...existing, sources: addSources(existing.sources, rule.sources) });
      }
    } else if (!findGroup(result, rule.name)) {
      result.push(rule);
    }
  }
  return [...result, ...kept.filter((group) => !placed.has(group))];
}

/** The groups after an AI result: new groups are added; a group with an existing name only adds its sources. */
export function mergeAiGroups(current: Group[], ai: Group[]): Group[] {
  const result = [...current];
  for (const group of ai) {
    const index = result.findIndex((item) => sameGroup(item.name, group.name));
    if (index >= 0) {
      result[index] = { ...result[index], sources: addSources(result[index].sources, group.sources) };
    } else {
      result.push({ ...group, origin: 'ai', ticked: false, suggestionsDone: false });
    }
  }
  return result;
}
