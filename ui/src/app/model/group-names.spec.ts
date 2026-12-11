import {
  cleanGroupName,
  findGroup,
  listOrder,
  mergeAiGroups,
  mergeRuleGroups,
  sameGroup,
  validGroupName,
} from './group-names';
import { Group, Source } from './mapping';

const TAG: Source = { signal: 'label', type: 'tag', tag: 'signed' };
const FOLDER: Source = {
  signal: 'location',
  type: 'folder',
  path: '/Sites/legal/documentLibrary/Contracts',
  includeSubfolders: true,
};

function group(name: string, origin: Group['origin'], ticked = false, sources: Source[] = []): Group {
  return { name, origin, ticked, sources, suggestionsDone: false };
}

describe('group names (same cases as GroupNamesTest)', () => {
  it('valid and invalid names', () => {
    for (const name of ['Contract', 'HR document', 'Contract EMEA', 'Vertrag', '\u5951\u7d04']) {
      expect(validGroupName(name)).toBe(true);
    }
    for (const name of ['', ' Contract', 'Contract ', '!!!', '-', '...', 'a'.repeat(101)]) {
      expect(validGroupName(name)).toBe(false);
    }
    expect(validGroupName('a'.repeat(100))).toBe(true);
  });

  it('cleans, compares and finds by key', () => {
    expect(cleanGroupName('  Contract  ')).toBe('Contract');
    expect(cleanGroupName('a'.repeat(150))).toHaveLength(100);
    expect(sameGroup('Contract', 'contracts')).toBe(true);
    expect(sameGroup('acme:contract', 'Contract')).toBe(true);
    expect(findGroup([group('Contract', 'rules')], 'CONTRACTS')?.name).toBe('Contract');
  });

  it('lists user groups, then AI groups, then rule groups; ticking does not move a group', () => {
    const groups = [
      group('Contract', 'rules', true),
      group('Typed', 'user'),
      group('Split', 'ai'),
      group('HR', 'rules'),
    ];
    expect(listOrder(groups).map((item) => item.name)).toEqual(['Typed', 'Split', 'Contract', 'HR']);
  });
});

describe('merging proposed groups', () => {
  it('a rule result replaces unticked rule and AI groups and keeps ticked and user groups', () => {
    const current = [
      group('Contract', 'rules', true),
      group('Staff', 'rules'),
      group('Split', 'ai'),
      group('Typed', 'user'),
    ];
    const merged = mergeRuleGroups(current, [group('Contract', 'rules', false, [FOLDER]), group('Invoice', 'rules')]);
    expect(merged.map((item) => item.name)).toEqual(['Contract', 'Invoice', 'Typed']);
    expect(merged[0].ticked).toBe(true);
    expect(merged[0].sources).toEqual([FOLDER]);
  });

  it('an AI group with an existing name only adds its sources', () => {
    const current = [group('signed', 'rules', true, [TAG])];
    const merged = mergeAiGroups(current, [group('Signed', 'ai', false, [TAG, FOLDER]), group('New', 'ai')]);
    expect(merged.map((item) => item.name)).toEqual(['signed', 'New']);
    expect(merged[0].origin).toBe('rules');
    expect(merged[0].ticked).toBe(true);
    expect(merged[0].sources).toEqual([TAG, FOLDER]);
    expect(merged[1].ticked).toBe(false);
  });
});
