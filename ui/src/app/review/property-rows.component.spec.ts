import { TestBed } from '@angular/core/testing';
import { PropertyRow } from '../model/mapping';
import { MappingStore } from '../state/mapping-store';
import { baseProviders, SEED_CONFIG, SEED_SCHEMA, useEnglish } from '../testing/test-setup';
import { PropertyRowsComponent } from './property-rows.component';

describe('PropertyRowsComponent', () => {
  function create(rows: PropertyRow[]) {
    TestBed.configureTestingModule({ imports: [PropertyRowsComponent], providers: baseProviders() });
    useEnglish();
    const store = TestBed.inject(MappingStore);
    store.config.set(SEED_CONFIG);
    store.loadIdentity('id', [], SEED_SCHEMA, [], null);
    const fixture = TestBed.createComponent(PropertyRowsComponent);
    fixture.componentRef.setInput('rows', rows);
    fixture.componentRef.setInput('target', SEED_CONFIG.targets[0]);
    const emitted: PropertyRow[][] = [];
    fixture.componentInstance.rowsChange.subscribe((value) => emitted.push(value));
    fixture.detectChanges();
    return { fixture, emitted };
  }

  it('prefills Created Date to createdDate with the datetime format', () => {
    const { fixture, emitted } = create([{ sourceProperty: '', targetProperty: '', dataType: 'string' }]);
    fixture.componentInstance.pick(0, 'cm:created');
    expect(emitted.at(-1)).toEqual([
      {
        sourceProperty: 'cm:created',
        targetProperty: 'createdDate',
        dataType: 'datetime',
        format: "yyyy-MM-dd'T'HH:mm:ssXXX",
      },
    ]);
  });

  it('removes a row and adds one', () => {
    const rows: PropertyRow[] = [
      { sourceProperty: 'cm:created', targetProperty: 'createdDate', dataType: 'datetime' },
      { sourceProperty: 'acme:country', targetProperty: 'country', dataType: 'string' },
    ];
    const { fixture, emitted } = create(rows);
    const buttons = fixture.nativeElement.querySelectorAll('[data-testid="remove-row"]');
    expect(buttons.length).toBe(2);
    buttons[0].click();
    expect(emitted.at(-1)).toEqual([rows[1]]);
    fixture.nativeElement.querySelector('[data-testid="add-property"]').click();
    expect(emitted.at(-1)?.length).toBe(3);
  });

  it('marks a typed title that is not in the schema and has no prefix as not found', async () => {
    const { fixture } = create([{ sourceProperty: '', targetProperty: '', dataType: 'string' }]);
    fixture.componentInstance.onType(0, 'Unknown thing');
    await fixture.componentInstance.resolve(0);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Not found in the repository');
  });
});
