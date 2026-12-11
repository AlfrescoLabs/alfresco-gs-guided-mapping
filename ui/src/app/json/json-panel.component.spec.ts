import { TestBed } from '@angular/core/testing';
import { clone } from '../model/clone';
import { WorkingMapping } from '../model/mapping';
import { MappingStore } from '../state/mapping-store';
import { baseProviders, SEED_CONFIG, SEED_GROUPS, SEED_SCHEMA, useEnglish } from '../testing/test-setup';
import { checkJson, position } from './json-check';
import { JsonPanelComponent } from './json-panel.component';

const MAPPING: WorkingMapping = {
  id: 'new-1',
  targetContentType: 'Contract',
  source: {
    signal: 'location',
    type: 'folder',
    path: '/Sites/legal/documentLibrary/Contracts',
    includeSubfolders: true,
  },
  properties: [
    { sourceProperty: 'acme:contract', targetProperty: 'contentType', dataType: 'string', generated: true },
    { sourceProperty: 'cm:created', targetProperty: 'createdDate', dataType: 'datetime' },
  ],
  acceptedFlags: [],
  status: 'suggested',
  reasonKey: 'reason.location',
  rev: 0,
};

describe('json panel', () => {
  let store: MappingStore;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [JsonPanelComponent], providers: baseProviders() });
    useEnglish();
    store = TestBed.inject(MappingStore);
    store.config.set(SEED_CONFIG);
    store.loadIdentity('id', [], SEED_SCHEMA, [], null, clone(SEED_GROUPS));
    store.applySuggestions([MAPPING]);
  });

  function render() {
    const fixture = TestBed.createComponent(JsonPanelComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('gives the position of a syntax error', () => {
    const result = checkJson('{\n  "formatVersion": 1,\n  "mappings": [,]\n}');
    expect(result.ok).toBe(false);
    if (!result.ok) {
      expect(result.problem.kind).toBe('syntax');
      expect(result.problem.line).toBe(3);
      expect(result.problem.column).toBe(16);
    }
    expect(position('ab\ncd', 4)).toEqual({ line: 2, column: 2 });
  });

  it('gives the position of a schema error', () => {
    const text = JSON.stringify(
      { formatVersion: 1, mappings: [{ ...store.mappingFile().mappings[0], targetContentType: '' }] },
      null,
      2,
    );
    const result = checkJson(text);
    expect(result.ok).toBe(false);
    if (!result.ok) {
      expect(result.problem.kind).toBe('schema');
      const line = text.split('\n')[result.problem.line - 1];
      expect(line).toContain('"targetContentType"');
    }
  });

  it('shows the summary with all rows counted', () => {
    const fixture = render();
    expect(fixture.nativeElement.querySelector('[data-testid="json-summary"]').textContent).toContain(
      '1 mappings, 2 properties',
    );
  });

  it('applies a valid edit to the store', () => {
    const fixture = render();
    const file = structuredCloneish(store.mappingFile());
    file.mappings[0].properties[1].targetProperty = 'created';
    fixture.componentInstance.onFocus();
    fixture.componentInstance.onInput(JSON.stringify(file, null, 2));
    expect(store.entries()[0].mapping.properties[1].targetProperty).toBe('created');
    expect(store.entries()[0].mapping.status).toBe('suggested');
  });

  it('typing a new target makes one group only, when the panel loses focus', () => {
    const fixture = render();
    const component = fixture.componentInstance;
    component.onFocus();
    for (const name of ['H', 'HR d', 'HR do', 'HR doc']) {
      const file = structuredCloneish(store.mappingFile());
      file.mappings[0].targetContentType = name;
      component.onInput(JSON.stringify(file, null, 2));
    }
    expect(
      store
        .groups()
        .filter((group) => group.name.startsWith('H'))
        .map((group) => group.name),
    ).toEqual(['HR document']);
    component.onBlur();
    expect(
      store
        .groups()
        .filter((group) => group.name.startsWith('H'))
        .map((group) => group.name),
    ).toEqual(['HR document', 'HR doc']);
    expect(store.groups().find((group) => group.name === 'HR doc')?.ticked).toBe(true);
  });

  it('a target name without a letter or digit is a problem', () => {
    const fixture = render();
    const file = structuredCloneish(store.mappingFile());
    file.mappings[0].targetContentType = '!!!';
    fixture.componentInstance.onInput(JSON.stringify(file, null, 2));
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="json-problem"]').textContent).toContain(
      'the target content type name is not valid',
    );
    expect(store.entries()[0].mapping.targetContentType).toBe('Contract');
  });

  it('keeps the generated row 0 and says so', () => {
    const fixture = render();
    const file = structuredCloneish(store.mappingFile());
    file.mappings[0].properties[0].sourceProperty = 'acme:other';
    fixture.componentInstance.onFocus();
    fixture.componentInstance.onInput(JSON.stringify(file, null, 2));
    fixture.detectChanges();
    expect(store.entries()[0].mapping.properties[0].sourceProperty).toBe('acme:contract');
    expect(fixture.nativeElement.querySelector('[data-testid="json-row-zero"]').textContent).toContain(
      'The first property row is generated',
    );
  });

  it('shows a problem and leaves the store unchanged', () => {
    const fixture = render();
    const before = store.revision();
    fixture.componentInstance.onFocus();
    fixture.componentInstance.onInput('{ "formatVersion": 1, ');
    fixture.detectChanges();
    expect(store.revision()).toBe(before);
    expect(fixture.nativeElement.querySelector('[data-testid="json-problem"]').textContent).toContain('Line 1');
  });
});

function structuredCloneish<T>(value: T): T {
  return JSON.parse(JSON.stringify(value)) as T;
}
