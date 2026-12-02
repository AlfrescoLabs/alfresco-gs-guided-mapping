import { TestBed } from '@angular/core/testing';
import { ApiService } from '../api/api.service';
import { WorkingMapping } from '../model/mapping';
import { MappingStore } from '../state/mapping-store';
import { baseProviders, SEED_CONFIG, SEED_SCHEMA, useEnglish } from '../testing/test-setup';
import { ReviewStepComponent } from './review-step.component';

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
    store.loadIdentity('id', [], SEED_SCHEMA, [], null);
    store.activeConnectionId.set('c-1');
  });

  async function render() {
    const fixture = TestBed.createComponent(ReviewStepComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  it('asks for suggestions once on the first entry', async () => {
    await render();
    await render();
    expect(api.suggestions).toHaveBeenCalledTimes(1);
    expect(store.entries().map((entry) => entry.mapping.id)).toEqual(['m-1', 'm-2']);
  });

  it('accept all clears every badge', async () => {
    const fixture = await render();
    expect(fixture.nativeElement.querySelectorAll('[data-testid="badge"]').length).toBe(2);
    fixture.nativeElement.querySelector('[data-testid="accept-all"]').click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('[data-testid="badge"]').length).toBe(0);
  });

  it('shows the template chips disabled', async () => {
    const fixture = await render();
    const chip: HTMLButtonElement = fixture.nativeElement.querySelector('[data-testid="template-contracts"]');
    expect(chip.disabled).toBe(true);
    expect(chip.textContent).toContain('Contracts');
  });

  it('opens a draft card with "Add a mapping"', async () => {
    const fixture = await render();
    fixture.nativeElement.querySelector('[data-testid="add-mapping"]').click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('[data-testid="mapping-card"]').length).toBe(3);
    expect(fixture.nativeElement.textContent).toContain('New mapping');
  });
});
