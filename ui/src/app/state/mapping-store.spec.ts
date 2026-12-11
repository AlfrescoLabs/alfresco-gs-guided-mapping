import { TestBed } from '@angular/core/testing';
import { ConfigResponse } from '../model/api';
import { Group, MappingFile, WorkingMapping } from '../model/mapping';
import { MappingStore } from './mapping-store';

const CONFIG: ConfigResponse = {
  namingTable: [],
  connectors: [],
  ai: { available: false, reason: 'not-configured', provider: '', model: '' },
  limits: {
    maxFolders: 2000,
    maxFolderDepth: 3,
    maxTags: 1000,
    maxCategoryNodes: 1000,
    maxCategoryDepth: 5,
    pageSize: 100,
  },
};

const CONTRACTS = {
  signal: 'location',
  type: 'folder',
  path: '/Sites/legal/documentLibrary/Contracts',
  includeSubfolders: true,
} as const;

function suggestion(id: string, target = 'Contract'): WorkingMapping {
  return {
    id,
    targetContentType: target,
    source: CONTRACTS,
    properties: [{ sourceProperty: 'x', targetProperty: 'contentType', dataType: 'string', generated: true }],
    acceptedFlags: [],
    status: 'suggested',
    reasonKey: 'reason.location',
    reasonParams: { source: 'legal / Contracts', target },
    rev: 0,
  };
}

const GROUPS: Group[] = [
  {
    name: 'Contract',
    origin: 'rules',
    ticked: true,
    sources: [],
    repositoryType: 'acme:contract',
    suggestionsDone: false,
  },
  {
    name: 'Invoice',
    origin: 'rules',
    ticked: true,
    sources: [],
    repositoryType: 'acme:invoice',
    suggestionsDone: false,
  },
  { name: 'Staff', origin: 'rules', ticked: false, sources: [], suggestionsDone: false },
];

describe('MappingStore', () => {
  let store: MappingStore;

  beforeEach(() => {
    store = TestBed.inject(MappingStore);
    store.config.set(CONFIG);
    store.loadIdentity(
      'fake|https://h|admin',
      [],
      null,
      [],
      null,
      GROUPS.map((group) => ({ ...group })),
    );
  });

  it('replaces temporary ids with the next m-<n>', () => {
    store.applySuggestions([suggestion('new-1'), suggestion('new-2', 'Invoice')]);
    expect(store.entries().map((entry) => entry.mapping.id)).toEqual(['m-1', 'm-2']);
    store.addMapping({ targetContentType: 'Invoice', source: CONTRACTS, properties: [] });
    expect(store.entries()[2].mapping.id).toBe('m-3');
    expect(store.entries()[2].mapping.status).toBe('accepted');
    expect(store.entries()[2].mapping.reasonKey).toBe('reason.manual');
  });

  it('increments revisions on every change', () => {
    store.applySuggestions([suggestion('new-1')]);
    const revision = store.revision();
    const key = store.entries()[0].localKey;
    store.accept(key);
    expect(store.revision()).toBe(revision + 1);
    expect(store.entries()[0].mapping.rev).toBe(1);
    expect(store.entries()[0].mapping.status).toBe('accepted');
  });

  it('an AI update makes a mapping a suggestion; a user edit keeps the status', () => {
    store.applySuggestions([suggestion('new-1')]);
    const key = store.entries()[0].localKey;
    store.accept(key);
    store.updateMapping(key, { targetContentType: 'Invoice' }, 'user');
    expect(store.entries()[0].mapping.status).toBe('accepted');
    expect(store.entries()[0].mapping.reasonKey).toBe('reason.edited');
    store.updateMapping(key, { targetContentType: 'Contract' }, 'ai');
    expect(store.entries()[0].mapping.status).toBe('suggested');
    expect(store.entries()[0].mapping.editedBy).toBe('ai');
  });

  it('regenerates row 0 when the target changes', () => {
    store.applySuggestions([suggestion('new-1')]);
    const key = store.entries()[0].localKey;
    store.updateMapping(key, { targetContentType: 'Invoice' }, 'user');
    expect(store.entries()[0].mapping.properties[0].sourceProperty).toBe('acme:invoice');
  });

  it('JSON edits keep the status by position and a changed id drops accepted flags', () => {
    store.applySuggestions([suggestion('new-1')]);
    const flag = { code: 'F1', subject: { source: CONTRACTS }, acceptedAt: 't' } as const;
    store.entries.set(
      store.entries().map((entry) => ({ ...entry, mapping: { ...entry.mapping, acceptedFlags: [flag] } })),
    );
    const file: MappingFile = store.mappingFile();
    store.setFromJson({ ...file, mappings: [{ ...file.mappings[0], id: 'm-7' }] });
    expect(store.entries()[0].mapping.status).toBe('suggested');
    expect(store.entries()[0].mapping.acceptedFlags).toEqual([]);
  });

  it('keeps duplicate ids as two entries', () => {
    store.applySuggestions([suggestion('new-1')]);
    const file = store.mappingFile();
    store.setFromJson({ ...file, mappings: [file.mappings[0], file.mappings[0]] });
    expect(store.entries().length).toBe(2);
    expect(store.entries()[0].localKey).not.toBe(store.entries()[1].localKey);
  });

  it('dropping accepted flags adds no undo step', () => {
    store.applySuggestions([suggestion('new-1')]);
    const key = store.entries()[0].localKey;
    store.acceptFlag(key, {
      code: 'F3',
      subject: { property: 'cm:title' },
      textKey: 'flag.F3',
      params: {},
      actions: [],
      acceptable: true,
      accepted: false,
    });
    expect(store.entries()[0].mapping.acceptedFlags.length).toBe(1);
    store.dropAcceptedFlags([{ index: 0, code: 'F3', subject: { property: 'cm:title' } }]);
    expect(store.entries()[0].mapping.acceptedFlags).toEqual([]);
    store.undo();
    expect(store.entries()[0].mapping.acceptedFlags).toEqual([]);
  });

  it('undo raises the revision and restores the content', () => {
    store.applySuggestions([suggestion('new-1')]);
    const key = store.entries()[0].localKey;
    store.deleteMapping(key);
    const revision = store.revision();
    store.undo();
    expect(store.entries().length).toBe(1);
    expect(store.revision()).toBeGreaterThan(revision);
    store.redo();
    expect(store.entries().length).toBe(0);
  });

  it('flag actions on rows', () => {
    store.addMapping({
      targetContentType: 'Contract',
      source: CONTRACTS,
      properties: [
        { sourceProperty: 'cm:created', targetProperty: 'createdDate', dataType: 'datetime' },
        { sourceProperty: 'cm:modified', targetProperty: 'createdDate', dataType: 'datetime' },
        { sourceProperty: 'acme:vendor', targetProperty: 'vendor', dataType: 'string' },
      ],
    });
    const key = store.entries()[0].localKey;
    store.removeLaterDuplicateRow(key, 'createdDate');
    expect(store.entries()[0].mapping.properties.map((row) => row.sourceProperty)).toEqual([
      'acme:contract',
      'cm:created',
      'acme:vendor',
    ]);
    store.removePropertyRows(key, 'acme:vendor');
    expect(store.entries()[0].mapping.properties.length).toBe(2);
  });

  it('moves mappings and opens a mapping as a draft', () => {
    store.applySuggestions([suggestion('new-1'), suggestion('new-2', 'Invoice')]);
    const second = store.entries()[1].localKey;
    store.move(second, 0);
    expect(store.entries()[0].mapping.targetContentType).toBe('Invoice');
    const draft = store.toDraft(second);
    expect(draft?.index).toBe(0);
    expect(store.entries().length).toBe(1);
  });

  it('adds old schema sources to the earlier sources on a new read', () => {
    const schema = {
      locations: [{ nodeId: 'n', path: '/Sites/a/documentLibrary/B', display: 'a / B', depth: 1 }],
      types: [],
      aspects: [],
      properties: [],
      tags: [],
      categories: [],
      caps: [],
      approximateTotals: false,
    };
    store.setSchema(schema);
    expect(store.earlierSources()).toEqual([]);
    store.setSchema({ ...schema, locations: [] });
    expect(store.earlierSources().length).toBe(1);
  });
  it('adds no undo step for an update that changes nothing', () => {
    store.applySuggestions([suggestion('new-1')]);
    const entry = store.entries()[0];
    const revision = store.revision();
    store.updateMapping(entry.localKey, { source: entry.mapping.source, targetContentType: 'Contract' }, 'user');
    expect(store.revision()).toBe(revision);
    store.updateMapping(entry.localKey, { targetContentType: 'Invoice' }, 'user');
    store.updateMapping(entry.localKey, { targetContentType: 'Invoice' }, 'user');
    store.undo();
    expect(store.entries()[0].mapping.targetContentType).toBe('Contract');
  });
  const group = (name: string) => store.groups().find((item) => item.name === name);

  it('applies suggestions and marks the set as done in one undo step', () => {
    const { token, ids } = store.applySuggestions(
      [suggestion('new-1'), suggestion('new-2', 'Invoice')],
      ['Contract', 'Invoice'],
    );
    expect(ids).toEqual(['m-1', 'm-2']);
    expect(group('Contract')?.suggestionsDone).toBe(true);
    expect(store.wasUndone(token)).toBe(false);
    store.undo();
    expect(store.entries()).toEqual([]);
    expect(group('Contract')?.suggestionsDone).toBe(false);
    expect(store.wasUndone(token)).toBe(true);
    store.redo();
    expect(store.wasUndone(token)).toBe(true);
  });

  it('renames a group and its mappings, keeps the status, and one undo restores both', () => {
    store.applySuggestions([suggestion('new-1')]);
    store.accept(store.entries()[0].localKey);
    expect(store.rename('Contract', 'Agreement')).toBe('ok');
    expect(store.entries()[0].mapping.targetContentType).toBe('Agreement');
    expect(store.entries()[0].mapping.status).toBe('accepted');
    expect(group('Agreement')?.origin).toBe('user');
    store.undo();
    expect(store.entries()[0].mapping.targetContentType).toBe('Contract');
    expect(group('Contract')).toBeDefined();
  });

  it('refuses a rename to the name of another group, and names that are not valid', () => {
    expect(store.rename('Contract', 'invoices')).toBe('taken');
    expect(store.rename('Contract', '!!!')).toBe('invalid');
    expect(store.rename('Contract', 'contracts')).toBe('ok');
  });

  it('a group with mappings cannot be unticked; unticking clears the mark', () => {
    store.applySuggestions([suggestion('new-1')], ['Contract']);
    expect(store.untick('Contract')).toBe('blocked');
    store.applySuggestions([], ['Invoice']);
    expect(store.untick('Invoice')).toBe('ok');
    expect(group('Invoice')?.suggestionsDone).toBe(false);
  });

  it('deletes only an unticked user group without mappings', () => {
    expect(store.deleteGroup('Staff')).toBe('blocked');
    expect(store.typeGroup('Memo')).toBe('ok');
    expect(store.deleteGroup('Memo')).toBe('blocked');
    store.untick('Memo');
    expect(store.deleteGroup('Memo')).toBe('ok');
    expect(group('Memo')).toBeUndefined();
  });

  it('a typed name ticks a matching group, else adds a ticked user group that is not done', () => {
    expect(store.typeGroup(' staff ')).toBe('ok');
    expect(group('Staff')?.ticked).toBe(true);
    expect(group('Staff')?.suggestionsDone).toBe(false);
    expect(store.typeGroup('Memo')).toBe('ok');
    expect(group('Memo')).toEqual({ name: 'Memo', origin: 'user', ticked: true, sources: [], suggestionsDone: false });
    expect(store.typeGroup('-')).toBe('invalid');
  });

  it('a repository type change rebuilds row 0 and keeps the status; type mappings keep their type', () => {
    store.applySuggestions([suggestion('new-1')]);
    store.accept(store.entries()[0].localKey);
    store.addMapping({
      targetContentType: 'Contract',
      source: { signal: 'type', type: 'contentType', contentType: 'acme:special' },
      properties: [],
    });
    store.setRepositoryType('Contract', 'acme:agreement');
    expect(store.entries()[0].mapping.properties[0].sourceProperty).toBe('acme:agreement');
    expect(store.entries()[0].mapping.status).toBe('accepted');
    expect(store.entries()[1].mapping.properties[0].sourceProperty).toBe('acme:special');
    store.setRepositoryType('Contract', undefined);
    expect(store.entries()[0].mapping.properties[0].sourceProperty).toBe('Contract');
  });

  it('a target set by the user uses the group spelling, and ticks and marks a hidden group', () => {
    store.applySuggestions([suggestion('new-1')]);
    const key = store.entries()[0].localKey;
    store.updateMapping(key, { targetContentType: 'contracts' }, 'user');
    expect(store.entries()[0].mapping.targetContentType).toBe('Contract');
    store.updateMapping(key, { targetContentType: 'staff' }, 'user');
    expect(store.entries()[0].mapping.targetContentType).toBe('Staff');
    expect(group('Staff')).toEqual(expect.objectContaining({ ticked: true, suggestionsDone: true }));
    store.updateMapping(key, { targetContentType: 'Memo' }, 'user');
    expect(group('Memo')).toEqual(expect.objectContaining({ origin: 'user', ticked: true, suggestionsDone: true }));
  });

  it('JSON edits apply at once; names are committed when the panel loses focus', () => {
    store.applySuggestions([suggestion('new-1')]);
    const file: MappingFile = store.mappingFile();
    store.setFromJson({ ...file, mappings: [{ ...file.mappings[0], targetContentType: 'H' }] });
    store.setFromJson({ ...file, mappings: [{ ...file.mappings[0], targetContentType: 'HR document' }] });
    expect(store.entries()[0].mapping.targetContentType).toBe('HR document');
    expect(group('HR document')).toBeUndefined();
    store.commitNames();
    expect(
      store
        .groups()
        .filter((item) => item.name.startsWith('H'))
        .map((item) => item.name),
    ).toEqual(['HR document']);
  });

  it('chat operations commit new names; suggest drops adds outside the set', () => {
    const add = (target: string) => ({
      op: 'add' as const,
      mapping: { id: 'new-1', targetContentType: target, source: CONTRACTS, properties: [] },
    });
    const chat = store.applyAiOperations([add('Memo')], {}, { kind: 'chat' });
    expect(chat.applied).toBe(1);
    expect(group('Memo')?.ticked).toBe(true);
    const suggest = store.applyAiOperations([add('Invoice'), add('Staff')], {}, { kind: 'suggest', set: ['Invoice'] });
    expect(suggest.applied).toBe(1);
    expect(suggest.droppedGroups).toEqual(['Staff']);
    expect(group('Staff')?.ticked).toBe(false);
  });

  it('proposed groups are not undo steps and stay after an undo', () => {
    store.tick('Staff');
    store.addAiGroups([{ name: 'Contract EMEA', origin: 'ai', ticked: false, sources: [], suggestionsDone: false }]);
    store.undo();
    expect(group('Staff')?.ticked).toBe(false);
    expect(group('Contract EMEA')).toBeDefined();
  });
});
