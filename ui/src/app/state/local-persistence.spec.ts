import { Entry, Group } from '../model/mapping';
import { LocalPersistence, migrateSaved, SavedState, StorageWarning } from './local-persistence';

class FakeStorage implements Storage {
  data = new Map<string, string>();
  quota = Number.MAX_SAFE_INTEGER;
  get length(): number {
    return this.data.size;
  }
  clear(): void {
    this.data.clear();
  }
  getItem(key: string): string | null {
    return this.data.get(key) ?? null;
  }
  key(index: number): string | null {
    return [...this.data.keys()][index] ?? null;
  }
  removeItem(key: string): void {
    this.data.delete(key);
  }
  setItem(key: string, value: string): void {
    const size = [...this.data.entries()].filter(([k]) => k !== key).reduce((sum, [, v]) => sum + v.length, 0);
    if (size + value.length > this.quota) {
      throw new Error('QuotaExceededError');
    }
    this.data.set(key, value);
  }
}

describe('LocalPersistence', () => {
  let storage: FakeStorage;
  let persistence: LocalPersistence;
  const warnings: StorageWarning[] = [];

  beforeEach(() => {
    storage = new FakeStorage();
    persistence = new LocalPersistence();
    persistence.use(storage);
    warnings.length = 0;
    persistence.onWarning((warning) => warnings.push(warning));
  });

  const state = { entries: [], schema: null, previousSchemaSources: [], baselineSampleId: 's-1' };

  it('saves and restores by identity, descriptors without password', () => {
    persistence.save('a|https://h|u', state);
    expect(persistence.load('a|https://h|u')?.baselineSampleId).toBe('s-1');
    persistence.saveDescriptor({
      name: 'A',
      connector: 'alfresco',
      baseUrl: 'https://h',
      username: 'u',
      identity: 'a|https://h|u',
    });
    expect(JSON.stringify(persistence.descriptors())).not.toContain('password');
    persistence.removeDescriptor('a|https://h|u');
    expect(persistence.descriptors()).toEqual([]);
    expect(persistence.load('a|https://h|u')).not.toBeNull();
  });

  it('evicts the oldest state when the quota is exceeded', () => {
    persistence.save('old', state);
    const oldTime = Date.now() - 1000;
    storage.data.set('gm:v1:state:old', JSON.stringify({ ...state, lastUsed: oldTime }));
    persistence.save('mid', state);
    storage.quota = [...storage.data.values()].reduce((sum, v) => sum + v.length, 0) + 10;
    persistence.save('new', state);
    expect(storage.getItem('gm:v1:state:old')).toBeNull();
    expect(storage.getItem('gm:v1:state:new')).not.toBeNull();
    expect(warnings).toContain('storage.evicted');
  });

  it('reports a full storage when nothing can be evicted', () => {
    storage.quota = 5;
    persistence.save('only', state);
    expect(warnings).toContain('storage.full');
  });

  it('detects data of another version', () => {
    expect(persistence.hasOtherVersion()).toBe(false);
    storage.data.set('gm:v0:state:x', '{}');
    expect(persistence.hasOtherVersion()).toBe(true);
  });

  it('warns about another tab when it writes', () => {
    window.dispatchEvent(new StorageEvent('storage', { key: 'gm:v1:state:x' }));
    expect(warnings).toContain('storage.otherTab');
  });
});

describe('migrateSaved (states saved by version 0.1.1)', () => {
  const schema = {
    locations: [],
    types: [{ qname: 'acme:contract', title: 'Contract', parent: 'cm:content', mandatoryAspects: [], properties: [] }],
    aspects: [],
    properties: [],
    tags: [],
    categories: [],
    caps: [],
    approximateTotals: false,
  };

  function entry(target: string, rowZero: string): Entry {
    return {
      localKey: target,
      outsideSchema: [],
      mapping: {
        id: 'm-1',
        targetContentType: target,
        source: { signal: 'label', type: 'tag', tag: 'signed' },
        properties: [{ sourceProperty: rowZero, targetProperty: 'contentType', dataType: 'string', generated: true }],
        acceptedFlags: [],
        status: 'accepted',
        reasonKey: 'reason.manual',
        rev: 1,
      },
    };
  }

  function saved(entries: Entry[]): SavedState {
    return { entries, schema, previousSchemaSources: [], baselineSampleId: null, lastUsed: 0 };
  }

  it('gives one ticked, done user group per target, with the repository type of the old row 0', () => {
    const result = migrateSaved(
      saved([
        entry('Contract', 'acme:contract'),
        entry('contracts', 'acme:contract'),
        entry('HR document', 'HR document'),
      ]),
    );
    expect(result.changed).toBe(false);
    expect(result.groups).toEqual([
      {
        name: 'Contract',
        origin: 'user',
        ticked: true,
        sources: [],
        suggestionsDone: true,
        repositoryType: 'acme:contract',
      },
      { name: 'HR document', origin: 'user', ticked: true, sources: [], suggestionsDone: true },
    ]);
    expect(result.entries.map((item) => item.mapping.targetContentType)).toEqual([
      'Contract',
      'contracts',
      'HR document',
    ]);
  });

  it('trims and cuts names, and names that are still not valid become "Unnamed <n>"', () => {
    const result = migrateSaved(saved([entry(' Memo ', 'x'), entry('a'.repeat(120), 'x'), entry('!!!', 'x')]));
    expect(result.changed).toBe(true);
    expect(result.entries.map((item) => item.mapping.targetContentType)).toEqual([
      'Memo',
      'a'.repeat(100),
      'Unnamed 1',
    ]);
  });

  it('keeps the groups of a state that has them', () => {
    const groups: Group[] = [{ name: 'Contract', origin: 'rules', ticked: false, sources: [], suggestionsDone: false }];
    expect(migrateSaved({ ...saved([]), groups }).groups).toBe(groups);
  });

  it('saved ticks come back after a reload', () => {
    const persistence = new LocalPersistence();
    persistence.use(new FakeStorage());
    const groups: Group[] = [{ name: 'Contract', origin: 'rules', ticked: true, sources: [], suggestionsDone: true }];
    persistence.save('id', { ...saved([]), groups });
    expect(persistence.load('id')?.groups?.[0].ticked).toBe(true);
  });
});
