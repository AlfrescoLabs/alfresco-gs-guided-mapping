import { TestBed } from '@angular/core/testing';
import { ApiService } from '../api/api.service';
import { AiGroupsResponse, ConfigResponse } from '../model/api';
import { Group } from '../model/mapping';
import { baseProviders, CONFIG, SEED_SCHEMA } from '../testing/test-setup';
import { GroupFlow } from './group-flow';
import { MappingStore } from './mapping-store';

const RULES: Group[] = [
  {
    name: 'Contract',
    origin: 'rules',
    ticked: false,
    sources: [],
    repositoryType: 'acme:contract',
    suggestionsDone: false,
  },
  { name: 'Staff', origin: 'rules', ticked: false, sources: [], suggestionsDone: false },
];
const AI: AiGroupsResponse = {
  available: true,
  groups: [
    { name: 'Contract EMEA', origin: 'ai', ticked: false, sources: [], reason: 'Split.', suggestionsDone: false },
  ],
  dropped: [{ name: 'Missing', textKey: 'groups.dropped.reference' }],
  trimmed: true,
};
const WITH_AI: ConfigResponse = { ...CONFIG, ai: { available: true, provider: 'p', model: 'm' } };

describe('GroupFlow', () => {
  const api = { groups: jest.fn(), aiGroups: jest.fn() };
  let store: MappingStore;
  let flow: GroupFlow;

  beforeEach(() => {
    api.groups.mockReset().mockResolvedValue({ groups: RULES });
    api.aiGroups.mockReset().mockResolvedValue(AI);
    TestBed.configureTestingModule({ providers: [...baseProviders(), { provide: ApiService, useValue: api }] });
    store = TestBed.inject(MappingStore);
    flow = TestBed.inject(GroupFlow);
    store.config.set(WITH_AI);
    store.loadIdentity('id', [], SEED_SCHEMA, [], null);
    store.activeConnectionId.set('c-1');
  });

  it('adds the rule groups, then the AI groups with their notes', async () => {
    await flow.afterSchemaRead();
    expect(store.groups().map((group) => group.name)).toEqual(['Contract', 'Staff', 'Contract EMEA']);
    expect(api.aiGroups.mock.calls[0][0].groups.map((group: Group) => group.name)).toEqual(['Contract', 'Staff']);
    expect(flow.dropped()).toEqual(AI.dropped);
    expect(flow.trimmed()).toBe(true);
    expect(flow.working()).toBe(false);
  });

  it('drops an AI result for another connection or an older schema read', async () => {
    let resolve: (value: AiGroupsResponse) => void = () => undefined;
    api.aiGroups.mockReturnValue(new Promise<AiGroupsResponse>((done) => (resolve = done)));
    const first = flow.afterSchemaRead();
    await new Promise((done) => setTimeout(done, 0));
    store.activeConnectionId.set('c-2');
    resolve(AI);
    await first;
    expect(store.groups().map((group) => group.name)).not.toContain('Contract EMEA');
  });

  it('keeps the rule groups and gives the reason when the AI is not available or fails', async () => {
    store.config.set(CONFIG);
    await flow.afterSchemaRead();
    expect(store.groups().length).toBe(2);
    expect(flow.unavailableReason()).toBe('not-configured');
    expect(api.aiGroups).not.toHaveBeenCalled();

    store.config.set(WITH_AI);
    api.aiGroups.mockResolvedValue({ available: false, reason: 'timeout', groups: [], dropped: [], trimmed: false });
    await flow.afterSchemaRead();
    expect(flow.unavailableReason()).toBe('timeout');

    api.aiGroups.mockRejectedValue(new Error('down'));
    await flow.afterSchemaRead();
    expect(flow.unavailableReason()).toBe('unreachable');
    expect(store.groups().map((group) => group.name)).toEqual(['Contract', 'Staff']);
  });

  it('"Read the schema again" keeps ticked and user groups and replaces the others', async () => {
    await flow.afterSchemaRead();
    store.tick('Contract');
    store.typeGroup('Memo');
    api.aiGroups.mockResolvedValue({ ...AI, groups: [] });
    await flow.afterSchemaRead();
    expect(store.groups().map((group) => group.name)).toEqual(['Contract', 'Staff', 'Memo']);
    expect(store.groups()[0].ticked).toBe(true);
  });
});
