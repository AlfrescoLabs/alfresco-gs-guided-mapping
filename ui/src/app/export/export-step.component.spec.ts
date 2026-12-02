import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ApiError, ApiService } from '../api/api.service';
import { CheckRunner } from '../api/check-runner';
import { CheckResponse, Flag } from '../model/api';
import { WorkingMapping } from '../model/mapping';
import { MappingStore } from '../state/mapping-store';
import { baseProviders, SEED_CONFIG, SEED_SCHEMA, useEnglish } from '../testing/test-setup';
import { ExportStepComponent } from './export-step.component';

const MAPPING: WorkingMapping = {
  id: 'new-1',
  targetContentType: 'Contract',
  source: { signal: 'property', type: 'property', property: 'cm:author', value: 'Lilian' },
  properties: [
    { sourceProperty: 'acme:contract', targetProperty: 'contentType', dataType: 'string', generated: true },
    { sourceProperty: 'acme:vendor', targetProperty: 'vendor', dataType: 'string' },
  ],
  acceptedFlags: [],
  status: 'suggested',
  reasonKey: 'reason.location',
  rev: 0,
};

const F0: Flag = {
  code: 'F0',
  textKey: 'flag.F0',
  params: {},
  actions: ['accept'],
  acceptable: false,
  accepted: false,
};
const F2: Flag = {
  code: 'F2',
  subject: { property: 'acme:vendor' },
  target: { kind: 'property', value: 'acme:vendor' },
  textKey: 'flag.F2',
  params: { property: 'Vendor', owner: 'Invoice', target: 'Contract' },
  actions: ['remove-property', 'accept-anyway'],
  acceptable: true,
  accepted: false,
};

function response(openFlags: number, flags: Flag[]): CheckResponse {
  return {
    revision: 1,
    sampleId: 's-1',
    sampleSize: 87,
    total: 1000,
    sampleMethod: 'dbid',
    openFlags,
    resetAcceptedFlags: [],
    notes: [],
    mappings: [
      {
        index: 0,
        id: 'm-1',
        status: openFlags ? 'toResolve' : 'ready',
        openCount: openFlags,
        descriptionKey: 'export.description.property',
        descriptionParams: { source: 'Author = Lilian', target: 'Contract', count: '1' },
        count: { estimate: 0, sampleSize: 87 },
        flags,
        preview: [],
      },
    ],
  };
}

describe('ExportStepComponent', () => {
  let store: MappingStore;
  const pending = signal(false);
  const resetCount = signal(0);
  const runner = {
    pending,
    resetCount,
    runNow: jest.fn().mockResolvedValue(undefined),
    takeNewSample: jest.fn(),
    setMode: jest.fn(),
  };
  const api = { export: jest.fn() };

  beforeEach(() => {
    pending.set(false);
    resetCount.set(0);
    api.export.mockReset();
    TestBed.configureTestingModule({
      imports: [ExportStepComponent],
      providers: [
        ...baseProviders(),
        { provide: ApiService, useValue: api },
        { provide: CheckRunner, useValue: runner },
      ],
    });
    useEnglish();
    store = TestBed.inject(MappingStore);
    store.config.set(SEED_CONFIG);
    store.loadIdentity('id', [], SEED_SCHEMA, [], null);
    store.activeConnectionId.set('c-1');
    store.applySuggestions([MAPPING]);
  });

  function render(result: CheckResponse) {
    store.checkResult.set(result);
    const fixture = TestBed.createComponent(ExportStepComponent);
    fixture.detectChanges();
    return fixture;
  }

  const download = (fixture: { nativeElement: HTMLElement }) =>
    fixture.nativeElement.querySelector('[data-testid="download"]') as HTMLButtonElement;

  it('disables the download with open flags and shows them', () => {
    const fixture = render(response(2, [F0, F2]));
    expect(download(fixture).disabled).toBe(true);
    const text = fixture.nativeElement.textContent;
    expect(text).toContain('1 mappings. 2 flags to resolve.');
    expect(text).toContain('"Vendor" belongs to the type Invoice, not Contract');
    expect(text).toContain('Remove "Vendor"');
    expect(text).toContain('No matches in the sample. Based on a sample of 87 items.');
    expect(text).toContain('Fix or accept 2 flags to enable the download.');
  });

  it('F0 Accept calls accept and stores nothing in acceptedFlags', () => {
    const fixture = render(response(1, [F0]));
    fixture.nativeElement.querySelector('[data-testid="action-accept"]').click();
    const mapping = store.entries()[0].mapping;
    expect(mapping.status).toBe('accepted');
    expect(mapping.acceptedFlags).toEqual([]);
  });

  it('accept anyway stores the flag, remove property removes the rows', () => {
    const fixture = render(response(1, [F2]));
    fixture.nativeElement.querySelector('[data-testid="action-accept-anyway"]').click();
    expect(store.entries()[0].mapping.acceptedFlags.map((flag) => flag.code)).toEqual(['F2']);
    fixture.nativeElement.querySelector('[data-testid="action-remove-property"]').click();
    expect(store.entries()[0].mapping.properties.map((row) => row.sourceProperty)).toEqual(['acme:contract']);
  });

  it('enables the download when clean and not pending', () => {
    const fixture = render(response(0, []));
    expect(download(fixture).disabled).toBe(false);
    pending.set(true);
    fixture.detectChanges();
    expect(download(fixture).disabled).toBe(true);
  });

  it('shows the open flags after a 409', async () => {
    api.export.mockRejectedValue(
      new ApiError(409, { code: 'EXPORT_BLOCKED', textKey: 'error.exportBlocked', openFlags: 3 }),
    );
    const fixture = render(response(0, []));
    await fixture.componentInstance.download();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="export-error"]').textContent).toContain(
      'Fix or accept 3 flags to enable the download.',
    );
  });

  it('shows the configured limit in the offset note', () => {
    const fixture = render({ ...response(0, []), notes: ['note.offsetLimit'], offsetLimit: 5000 });
    expect(fixture.nativeElement.querySelector('[data-testid="note"]').textContent).toContain(
      'The sample comes from the first 5000 documents only',
    );
  });

  it('shows the reset message only when flags were reset', () => {
    const fixture = render(response(0, []));
    expect(fixture.nativeElement.querySelector('[data-testid="reset-flags"]')).toBeNull();
    resetCount.set(2);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="reset-flags"]').textContent).toContain(
      '2 accepted flags that depend on the sample need a new decision',
    );
  });
});
