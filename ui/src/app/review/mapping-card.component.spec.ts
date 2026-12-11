import { TestBed } from '@angular/core/testing';
import { ApiService } from '../api/api.service';
import { WorkingMapping } from '../model/mapping';
import { MappingStore } from '../state/mapping-store';
import { clone } from '../model/clone';
import { baseProviders, SEED_CONFIG, SEED_GROUPS, SEED_SCHEMA, useEnglish } from '../testing/test-setup';
import { MappingCardComponent } from './mapping-card.component';

function mapping(id: string, path: string, target: string): WorkingMapping {
  return {
    id,
    targetContentType: target,
    source: { signal: 'location', type: 'folder', path, includeSubfolders: true },
    properties: [
      { sourceProperty: target, targetProperty: 'contentType', dataType: 'string', generated: true },
      { sourceProperty: 'cm:created', targetProperty: 'createdDate', dataType: 'datetime' },
    ],
    acceptedFlags: [],
    status: 'suggested',
    reasonKey: 'reason.location',
    reasonParams: { source: 'legal / Contracts', target },
    rev: 0,
  };
}

describe('MappingCardComponent', () => {
  let store: MappingStore;
  const api = { lookup: jest.fn() };

  beforeEach(() => {
    api.lookup.mockReset();
    TestBed.configureTestingModule({
      imports: [MappingCardComponent],
      providers: [...baseProviders(), { provide: ApiService, useValue: api }],
    });
    useEnglish();
    store = TestBed.inject(MappingStore);
    store.config.set(SEED_CONFIG);
    store.loadIdentity('id', [], SEED_SCHEMA, [], null, clone(SEED_GROUPS));
    store.activeConnectionId.set('c-1');
    store.applySuggestions([
      mapping('new-1', '/Sites/legal/documentLibrary/Contracts', 'Contract'),
      mapping('new-2', '/Sites/finance/documentLibrary/Invoices', 'Invoice'),
    ]);
  });

  function card(index: number) {
    const fixture = TestBed.createComponent(MappingCardComponent);
    fixture.componentRef.setInput('entry', store.entries()[index]);
    fixture.componentRef.setInput('index', index);
    fixture.componentRef.setInput('total', store.entries().length);
    fixture.detectChanges();
    return fixture;
  }

  it('shows the read mode without row 0', () => {
    const fixture = card(0);
    const text: string = fixture.nativeElement.textContent;
    expect(text).toContain('Suggested from the location "legal / Contracts" for Contract.');
    expect(fixture.nativeElement.querySelector('[data-testid="source-label"]').textContent).toContain(
      'legal / Contracts',
    );
    const chips = Array.from(fixture.nativeElement.querySelectorAll('[data-testid="property-chip"]')).map((chip) =>
      (chip as HTMLElement).textContent?.trim(),
    );
    expect(chips).toEqual(['Created Date to createdDate']);
  });

  it('disables Move up on the first card and Move down on the last, and moves', () => {
    const first = card(0);
    expect(first.nativeElement.querySelector('[data-testid="move-up"]').disabled).toBe(true);
    expect(first.nativeElement.querySelector('[data-testid="move-down"]').disabled).toBe(false);
    const last = card(1);
    expect(last.nativeElement.querySelector('[data-testid="move-down"]').disabled).toBe(true);
    const key = store.entries()[0].localKey;
    first.nativeElement.querySelector('[data-testid="move-down"]').click();
    expect(store.entries()[1].localKey).toBe(key);
  });

  it('looks up a typed location that is not in the schema', async () => {
    api.lookup.mockResolvedValue({
      found: true,
      outsideSchema: true,
      item: { nodeId: 'n9', path: '/Sites/legal/documentLibrary/Archive', display: 'legal / Archive', depth: 1 },
    });
    const fixture = card(0);
    fixture.componentInstance.edit();
    fixture.componentInstance.onTyped('legal / Archive');
    await fixture.componentInstance.resolveSource();
    expect(api.lookup).toHaveBeenCalledWith('c-1', 'location', 'legal / Archive');
    const entry = store.entries()[0];
    expect(entry.mapping.source).toEqual({
      signal: 'location',
      type: 'folder',
      path: '/Sites/legal/documentLibrary/Archive',
      includeSubfolders: true,
    });
    expect(entry.outsideSchema).toContain('/Sites/legal/documentLibrary/Archive');
    expect(entry.mapping.reasonKey).toBe('reason.edited');
  });

  it('keeps Done disabled for a value that is not found', async () => {
    api.lookup.mockResolvedValue({ found: false, outsideSchema: false, item: null });
    const fixture = card(0);
    fixture.componentInstance.edit();
    fixture.componentInstance.onKind('label');
    fixture.componentInstance.onTyped('nothing');
    await fixture.componentInstance.resolveSource();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="not-found"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('[data-testid="done"]').disabled).toBe(true);
  });

  it('sets "Edited by you" after a source change and keeps the status', () => {
    const fixture = card(0);
    fixture.componentInstance.edit();
    fixture.componentInstance.pickSource('/Sites/finance/documentLibrary/Invoices');
    const entry = store.entries()[0];
    expect(entry.mapping.reasonKey).toBe('reason.edited');
    expect(entry.mapping.status).toBe('suggested');
    expect(entry.mapping.properties[0].generated).toBe(true);
  });

  it('adds a finished draft as an accepted mapping at its position', () => {
    const fixture = TestBed.createComponent(MappingCardComponent);
    fixture.componentRef.setInput('draft', { index: 1, source: null, targetContentType: '', properties: [] });
    fixture.detectChanges();
    const component = fixture.componentInstance;
    expect(component.canFinish()).toBe(false);
    component.onKind('label');
    component.pickSource('tag:signed');
    component.commitTarget('Contract');
    expect(component.canFinish()).toBe(true);
    component.done();
    expect(store.entries().length).toBe(3);
    expect(store.entries()[1].mapping).toEqual(
      expect.objectContaining({
        id: 'm-3',
        status: 'accepted',
        reasonKey: 'reason.manual',
        source: { signal: 'label', type: 'tag', tag: 'signed' },
      }),
    );
  });
  it('the target field offers the ticked groups and refuses names without a letter or digit', () => {
    const fixture = TestBed.createComponent(MappingCardComponent);
    fixture.componentRef.setInput('draft', { index: 0, source: null, targetContentType: '', properties: [] });
    fixture.detectChanges();
    const component = fixture.componentInstance;
    expect(component.targetOptions()).toEqual(['HR document', 'Contract', 'Invoice']);
    component.onTargetText('inv');
    expect(component.targetOptions()).toEqual(['Invoice']);
    component.commitTarget('!!!');
    expect(component.targetError()).toBe('groups.nameInvalid');
    expect(component.target()).toBe('');
    component.commitTarget('  Memo  ');
    expect(component.target()).toBe('Memo');
    expect(component.targetError()).toBeNull();
  });
});
