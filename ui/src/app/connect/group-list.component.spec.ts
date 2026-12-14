import { TestBed } from '@angular/core/testing';
import { ApiService } from '../api/api.service';
import { Group, WorkingMapping } from '../model/mapping';
import { GroupFlow } from '../state/group-flow';
import { MappingStore } from '../state/mapping-store';
import { baseProviders, CONFIG, SEED_SCHEMA, useEnglish } from '../testing/test-setup';
import { GroupListComponent, MAX_SHOWN } from './group-list.component';

function rule(name: string, ticked = false): Group {
  return { name, origin: 'rules', ticked, sources: [], suggestionsDone: false };
}

function mapping(target: string): WorkingMapping {
  return {
    id: 'm-1',
    targetContentType: target,
    source: { signal: 'type', type: 'contentType', contentType: 'acme:contract' },
    properties: [],
    acceptedFlags: [],
    status: 'accepted',
    reasonKey: 'reason.manual',
    rev: 1,
  };
}

describe('GroupListComponent', () => {
  let store: MappingStore;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [GroupListComponent],
      providers: [...baseProviders(), { provide: ApiService, useValue: {} }],
    });
    useEnglish();
    store = TestBed.inject(MappingStore);
    store.config.set(CONFIG);
  });

  function render(groups: Group[]) {
    store.loadIdentity('id', [], SEED_SCHEMA, [], null, groups);
    const fixture = TestBed.createComponent(GroupListComponent);
    fixture.detectChanges();
    return fixture;
  }

  const shownNames = (component: GroupListComponent) => component.shown().map((group) => group.name);

  it('lists user, AI, then rule groups; ticking does not move a group', () => {
    const groups = [
      rule('Contract'),
      { ...rule('Split'), origin: 'ai' as const },
      { ...rule('Typed'), origin: 'user' as const },
    ];
    const fixture = render(groups);
    const component = fixture.componentInstance;
    expect(shownNames(component)).toEqual(['Typed', 'Split', 'Contract']);
    component.onTick(component.shown()[2], true);
    expect(shownNames(component)).toEqual(['Typed', 'Split', 'Contract']);
  });

  it('shows at most 30 groups but never hides ticked, user or AI groups, with a note', () => {
    const groups = Array.from({ length: 40 }, (_, i) => rule('Group ' + (i + 1), i === 39));
    const fixture = render(groups);
    const component = fixture.componentInstance;
    expect(component.shown().length).toBe(MAX_SHOWN);
    expect(shownNames(component)).toContain('Group 40');
    expect(component.leftOut()).toBe(10);
    expect(fixture.nativeElement.querySelector('[data-testid="groups-left-out"]').textContent).toContain('10 more');
  });

  it('typing the name of a hidden group shows and ticks it', () => {
    const groups = Array.from({ length: 40 }, (_, i) => rule('Group ' + (i + 1)));
    const component = render(groups).componentInstance;
    expect(shownNames(component)).not.toContain('Group 35');
    component.typed.set('group 35');
    component.addTyped();
    expect(shownNames(component)).toContain('Group 35');
    expect(store.groups().find((group) => group.name === 'Group 35')?.ticked).toBe(true);
  });

  it('refuses names that are not valid or taken', () => {
    const component = render([rule('Contract'), rule('Invoice')]).componentInstance;
    component.typed.set('-');
    component.addTyped();
    expect(component.typeError()).toBe('groups.nameInvalid');
    component.startRename(component.shown()[0]);
    component.renameText.set('invoices');
    component.finishRename(component.shown()[0]);
    expect(component.renameError()).toBe('groups.nameTaken');
  });

  it('the rename field takes the focus; Enter and Escape give it back to the Rename button', () => {
    const fixture = render([rule('Contract'), rule('Invoice')]);
    const element: HTMLElement = fixture.nativeElement;
    const button = (name: string) =>
      element.querySelector<HTMLButtonElement>(`[data-testid="group-rename"][aria-label="Rename ${name}"]`);
    const field = () => element.querySelector<HTMLInputElement>('[data-testid="group-rename-input"]')!;

    button('Contract')!.click();
    fixture.detectChanges();
    expect(document.activeElement).toBe(field());
    expect([field().selectionStart, field().selectionEnd]).toEqual([0, 'Contract'.length]);
    field().value = 'Contract file';
    field().dispatchEvent(new Event('input'));
    field().dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
    fixture.detectChanges();
    expect(store.groups().map((group) => group.name)).toContain('Contract file');
    expect(document.activeElement).toBe(button('Contract file'));

    button('Invoice')!.click();
    fixture.detectChanges();
    field().dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    fixture.detectChanges();
    expect(element.querySelector('[data-testid="group-rename-input"]')).toBeNull();
    expect(document.activeElement).toBe(button('Invoice'));
  });

  it('a blur in the rename field keeps the new name and does not move the focus', () => {
    const fixture = render([rule('Contract')]);
    const element: HTMLElement = fixture.nativeElement;
    element.querySelector<HTMLButtonElement>('[data-testid="group-rename"]')!.click();
    fixture.detectChanges();
    const field = element.querySelector<HTMLInputElement>('[data-testid="group-rename-input"]')!;
    field.value = 'Contracts';
    field.dispatchEvent(new Event('input'));
    const typeName = element.querySelector<HTMLInputElement>('[data-testid="group-type-name"]')!;
    typeName.focus();
    fixture.detectChanges();
    expect(store.groups().map((group) => group.name)).toEqual(['Contracts']);
    expect(document.activeElement).toBe(typeName);
  });

  it('a group with mappings cannot be unticked and shows the hint', () => {
    store.loadIdentity('id', [], SEED_SCHEMA, [], null, [rule('Contract', true)]);
    store.addMapping({ targetContentType: 'Contract', source: mapping('Contract').source, properties: [] });
    const fixture = TestBed.createComponent(GroupListComponent);
    fixture.detectChanges();
    fixture.componentInstance.onTick(fixture.componentInstance.shown()[0], false);
    fixture.detectChanges();
    expect(store.groups()[0].ticked).toBe(true);
    expect(fixture.nativeElement.querySelector('[data-testid="group-untick-hint"]').textContent).toContain(
      'Delete the mappings of this group first.',
    );
  });

  it('deletes only unticked user groups without mappings', () => {
    const fixture = render([rule('Contract'), { ...rule('Typed'), origin: 'user' as const }]);
    const component = fixture.componentInstance;
    expect(component.canDelete(component.shown()[1])).toBe(false);
    expect(component.canDelete(component.shown()[0])).toBe(true);
    component.remove(component.shown()[0]);
    expect(store.groups().map((group) => group.name)).toEqual(['Contract']);
  });

  it('shows the AI status: unavailable with its reason, and dropped groups', () => {
    const fixture = render([rule('Contract')]);
    const flow = TestBed.inject(GroupFlow);
    flow.dropped.set([{ name: 'Missing', textKey: 'groups.dropped.reference' }]);
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent;
    expect(text).toContain('The AI is not available');
    expect(text).toContain('I dropped the proposed group "Missing"');
  });
});
