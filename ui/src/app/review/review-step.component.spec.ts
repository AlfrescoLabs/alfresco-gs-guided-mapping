import { TestBed } from '@angular/core/testing';
import { clone } from '../model/clone';
import { ApiService } from '../api/api.service';
import { WorkingMapping } from '../model/mapping';
import { MappingStore } from '../state/mapping-store';
import { baseProviders, SEED_CONFIG, SEED_GROUPS, SEED_SCHEMA, useEnglish } from '../testing/test-setup';
import { ReviewStepComponent } from './review-step.component';
import { SuggestionRunner } from './suggestion-runner';

const SUGGESTION: WorkingMapping = {
  id: 'new-1',
  targetContentType: 'Contract',
  source: {
    signal: 'location',
    type: 'folder',
    path: '/Sites/legal/documentLibrary/Contracts',
    includeSubfolders: true,
  },
  properties: [{ sourceProperty: 'Contract', targetProperty: 'contentType', dataType: 'string', generated: true }],
  acceptedFlags: [],
  status: 'suggested',
  reasonKey: 'reason.location',
  reasonParams: { source: 'legal / Contracts', target: 'Contract' },
  rev: 0,
};

describe('ReviewStepComponent', () => {
  const api = { suggestions: jest.fn(), lookup: jest.fn() };
  let store: MappingStore;

  beforeEach(() => {
    api.suggestions
      .mockReset()
      .mockResolvedValue({ mappings: [SUGGESTION, { ...SUGGESTION, id: 'new-2', targetContentType: 'Invoice' }] });
    TestBed.configureTestingModule({
      imports: [ReviewStepComponent],
      providers: [...baseProviders(), { provide: ApiService, useValue: api }],
    });
    useEnglish();
    store = TestBed.inject(MappingStore);
    store.config.set(SEED_CONFIG);
    store.loadIdentity('id', [], SEED_SCHEMA, [], null, clone(SEED_GROUPS));
    store.activeConnectionId.set('c-1');
  });

  async function render() {
    const fixture = TestBed.createComponent(ReviewStepComponent);
    fixture.detectChanges();
    const runner = TestBed.inject(SuggestionRunner);
    for (let i = 0; i < 20 && runner.running(); i++) {
      await new Promise((resolve) => setTimeout(resolve, 0));
    }
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  it('runs suggestions for the ticked groups that are not done, once per group', async () => {
    await render();
    expect(api.suggestions).toHaveBeenCalledTimes(1);
    expect(api.suggestions.mock.calls[0][1].set.map((group: { name: string }) => group.name)).toEqual([
      'HR document',
      'Contract',
      'Invoice',
    ]);
    expect(store.entries().map((entry) => entry.mapping.id)).toEqual(['m-1', 'm-2']);
    await render();
    expect(api.suggestions).toHaveBeenCalledTimes(1);
  });

  it('a group of the set without a card gets one empty draft', async () => {
    const fixture = await render();
    expect(fixture.nativeElement.querySelectorAll('[data-testid="mapping-card"]').length).toBe(3);
    expect(fixture.nativeElement.textContent).toContain('New mapping');
  });

  it('accept all clears every badge', async () => {
    const fixture = await render();
    expect(fixture.nativeElement.querySelectorAll('[data-testid="badge"]').length).toBe(2);
    fixture.nativeElement.querySelector('[data-testid="accept-all"]').click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('[data-testid="badge"]').length).toBe(0);
  });

  it('opens a draft card with "Add a mapping"', async () => {
    const fixture = await render();
    fixture.nativeElement.querySelector('[data-testid="add-mapping"]').click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('[data-testid="mapping-card"]').length).toBe(4);
  });
});
