import { TestBed } from '@angular/core/testing';
import { CheckRequest, CheckResponse, RepositorySchema } from '../model/api';
import { MappingStore } from '../state/mapping-store';
import { ApiService } from './api.service';
import { CheckRunner } from './check-runner';

const SCHEMA: RepositorySchema = {
  locations: [],
  types: [],
  aspects: [],
  properties: [],
  tags: [],
  categories: [],
  caps: [],
  approximateTotals: false,
};

function response(revision: number, extra: Partial<CheckResponse> = {}): CheckResponse {
  return {
    revision,
    sampleId: null,
    sampleSize: null,
    total: null,
    sampleMethod: null,
    openFlags: 0,
    resetAcceptedFlags: [],
    notes: [],
    mappings: [],
    ...extra,
  };
}

describe('CheckRunner', () => {
  let store: MappingStore;
  let runner: CheckRunner;
  let calls: { request: CheckRequest; resolve: (r: CheckResponse) => void }[];

  beforeEach(() => {
    jest.useFakeTimers();
    calls = [];
    const api = {
      check: (request: CheckRequest) => new Promise<CheckResponse>((resolve) => calls.push({ request, resolve })),
      sample: jest.fn().mockResolvedValue({ sampleId: 'new-sample', sampleSize: 100, total: 60, method: 'dbid' }),
    };
    TestBed.configureTestingModule({ providers: [{ provide: ApiService, useValue: api }] });
    store = TestBed.inject(MappingStore);
    store.loadIdentity('id', [], SCHEMA, [], null);
    store.activeConnectionId.set('c-1');
    runner = TestBed.inject(CheckRunner);
  });

  afterEach(() => jest.useRealTimers());

  function change(): void {
    store.revision.update((value) => value + 1);
    TestBed.tick();
  }

  it('sends one review call for three changes within 300 ms', () => {
    runner.setMode('review');
    TestBed.tick();
    change();
    jest.advanceTimersByTime(100);
    change();
    jest.advanceTimersByTime(100);
    change();
    jest.advanceTimersByTime(499);
    expect(calls.length).toBe(0);
    jest.advanceTimersByTime(1);
    expect(calls.length).toBe(1);
    expect(calls[0].request.mode).toBe('review');
    expect(calls[0].request.revision).toBe(store.revision());
  });

  it('ignores an older answer that arrives after a newer one', async () => {
    runner.setMode('review');
    TestBed.tick();
    const firstRun = runner.runNow();
    const first = calls[0];
    change();
    const second = runner.runNow();
    calls[1].resolve(response(calls[1].request.revision, { openFlags: 2 }));
    await second;
    first.resolve(response(first.request.revision, { openFlags: 9 }));
    await firstRun;
    expect(store.checkResult()?.openFlags).toBe(2);
  });

  it('keeps pending until the latest answer returns', async () => {
    runner.setMode('export');
    TestBed.tick();
    expect(runner.pending()).toBe(true);
    jest.advanceTimersByTime(500);
    expect(runner.pending()).toBe(true);
    calls[0].resolve(response(calls[0].request.revision));
    await Promise.resolve();
    await Promise.resolve();
    expect(runner.pending()).toBe(false);
  });

  it('sets the baseline from the first sample and drops reset flags', async () => {
    runner.setMode('export');
    TestBed.tick();
    const run = runner.runNow();
    calls[0].resolve(response(calls[0].request.revision, { sampleId: 's-1' }));
    await run;
    expect(store.baselineSampleId()).toBe('s-1');

    const drop = jest.spyOn(store, 'dropAcceptedFlags');
    const second = runner.runNow();
    expect(calls[1].request.baselineSampleId).toBe('s-1');
    calls[1].resolve(
      response(calls[1].request.revision, {
        sampleId: 's-2',
        resetAcceptedFlags: [
          { index: 0, mappingId: 'm-1', code: 'F3', subject: { kind: 'property', value: 'cm:title' } as never },
        ],
      }),
    );
    await second;
    expect(drop).toHaveBeenCalled();
    expect(store.baselineSampleId()).toBe('s-2');
  });

  it('a new sample becomes the baseline before the check', async () => {
    runner.setMode('export');
    TestBed.tick();
    const done = runner.takeNewSample();
    await Promise.resolve();
    await Promise.resolve();
    expect(store.baselineSampleId()).toBe('new-sample');
    expect(runner.resetCount()).toBe(0);
    calls[calls.length - 1].resolve(response(store.revision()));
    await done;
  });
});
