import { TestBed } from '@angular/core/testing';
import { ConfigResponse } from '../model/api';
import { MappingFile, WorkingMapping } from '../model/mapping';
import { MappingStore } from './mapping-store';

const CONFIG: ConfigResponse = {
  targets: [
    { name: 'Contract', synonyms: [], repositoryTypes: ['acme:contract'], properties: [] },
    { name: 'Invoice', synonyms: [], repositoryTypes: ['acme:invoice'], properties: [] },
  ],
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

describe('MappingStore', () => {
  let store: MappingStore;

  beforeEach(() => {
    store = TestBed.inject(MappingStore);
    store.config.set(CONFIG);
    store.loadIdentity('fake|https://h|admin', [], null, [], null);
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
});
