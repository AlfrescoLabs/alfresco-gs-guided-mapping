import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { AiAssistant, SuggestOutcome } from '../ai/ai-assistant';
import { ApiService } from '../api/api.service';
import { ConfigResponse } from '../model/api';
import { clone } from '../model/clone';
import { WorkingMapping } from '../model/mapping';
import { MappingStore } from '../state/mapping-store';
import { baseProviders, CONFIG, SEED_GROUPS, SEED_SCHEMA } from '../testing/test-setup';
import { ReviewDrafts } from './review-drafts';
import { SuggestionRunner } from './suggestion-runner';

function card(id: string, target: string): WorkingMapping {
  return {
    id,
    targetContentType: target,
    source: { signal: 'type', type: 'contentType', contentType: 'acme:' + target.toLowerCase() },
    properties: [{ sourceProperty: 'x', targetProperty: 'contentType', dataType: 'string', generated: true }],
    acceptedFlags: [],
    status: 'suggested',
    reasonKey: 'reason.type',
    rev: 0,
  };
}

const WITH_AI: ConfigResponse = { ...CONFIG, ai: { available: true, provider: 'p', model: 'm' } };

describe('SuggestionRunner', () => {
  const api = { suggestions: jest.fn() };
  const assistant = { busy: signal(false), suggest: jest.fn() };
  let store: MappingStore;
  let runner: SuggestionRunner;
  let drafts: ReviewDrafts;

  beforeEach(() => {
    api.suggestions.mockReset().mockResolvedValue({ mappings: [card('new-1', 'Contract'), card('new-2', 'Invoice')] });
    assistant.suggest.mockReset().mockResolvedValue('applied' as SuggestOutcome);
    assistant.busy.set(false);
    TestBed.configureTestingModule({
      providers: [
        ...baseProviders(),
        { provide: ApiService, useValue: api },
        { provide: AiAssistant, useValue: assistant },
      ],
    });
    store = TestBed.inject(MappingStore);
    runner = TestBed.inject(SuggestionRunner);
    drafts = TestBed.inject(ReviewDrafts);
    store.config.set(WITH_AI);
    store.loadIdentity('id', [], SEED_SCHEMA, [], null, clone(SEED_GROUPS));
    store.activeConnectionId.set('c-1');
  });

  const names = () => store.entries().map((entry) => entry.mapping.targetContentType);

  it('suggests for the set, marks it in the same undo step and opens one draft for a group without a card', async () => {
    await runner.request();
    expect(names()).toEqual(['Contract', 'Invoice']);
    expect(store.groups().every((group) => group.suggestionsDone)).toBe(true);
    expect(assistant.suggest).toHaveBeenCalledWith(
      ['HR document', 'Contract', 'Invoice'],
      ['m-1', 'm-2'],
      expect.any(Function),
    );
    expect(drafts.drafts().map((draft) => draft.targetContentType)).toEqual(['HR document']);
    store.undo();
    expect(store.entries()).toEqual([]);
    expect(store.groups().some((group) => group.suggestionsDone)).toBe(false);
  });

  it('an empty set makes no call, and a second request during a run adds no duplicate cards', async () => {
    const first = runner.request();
    const second = runner.request();
    await first;
    await second;
    expect(api.suggestions).toHaveBeenCalledTimes(1);
    expect(names()).toEqual(['Contract', 'Invoice']);
    await runner.request();
    expect(api.suggestions).toHaveBeenCalledTimes(1);
  });

  it('a failed rules call leaves the set unmarked and skips the AI', async () => {
    api.suggestions.mockRejectedValue(new Error('down'));
    await runner.request();
    expect(store.groups().some((group) => group.suggestionsDone)).toBe(false);
    expect(assistant.suggest).not.toHaveBeenCalled();
    expect(runner.error()).not.toBeNull();
  });

  it('a failed AI call keeps the mark', async () => {
    assistant.suggest.mockResolvedValue('failed');
    await runner.request();
    expect(store.groups().every((group) => group.suggestionsDone)).toBe(true);
  });

  it('undo of the run step drops the pending AI answer, also after a redo; a tick keeps it', async () => {
    let current: (() => boolean) | undefined;
    assistant.suggest.mockImplementation(async (_set: string[], _ids: string[], isCurrent: () => boolean) => {
      current = isCurrent;
      return 'applied';
    });
    await runner.request();
    store.typeGroup('Staff');
    expect(current?.()).toBe(true);
    store.undo();
    store.undo();
    store.redo();
    expect(current?.()).toBe(false);
  });

  it('waits while the AI helper is busy', async () => {
    assistant.busy.set(true);
    const run = runner.request();
    await new Promise((done) => setTimeout(done, 50));
    expect(api.suggestions).not.toHaveBeenCalled();
    assistant.busy.set(false);
    await run;
    expect(api.suggestions).toHaveBeenCalledTimes(1);
  });

  it('no new run after the only card of a group moves to another target', async () => {
    await runner.request();
    drafts.clear();
    const invoice = store.entries()[1].localKey;
    store.updateMapping(invoice, { targetContentType: 'Contract' }, 'user');
    await runner.request();
    expect(api.suggestions).toHaveBeenCalledTimes(1);
    expect(assistant.suggest).toHaveBeenCalledTimes(1);
    expect(drafts.drafts()).toEqual([]);
  });

  it('unticking and ticking again clears the mark and starts a new run for the group', async () => {
    await runner.request();
    store.deleteMapping(store.entries()[1].localKey);
    store.untick('Invoice');
    store.tick('Invoice');
    api.suggestions.mockResolvedValue({ mappings: [card('new-1', 'Invoice')] });
    await runner.request();
    expect(api.suggestions.mock.calls[1][1].set.map((group: { name: string }) => group.name)).toEqual(['Invoice']);
  });
});
