import { TestBed } from '@angular/core/testing';
import { MatSelect } from '@angular/material/select';
import { By } from '@angular/platform-browser';
import { ConnectionResponse } from '../model/api';
import { MappingStore } from '../state/mapping-store';
import { baseProviders, CONFIG, EMPTY_SCHEMA, SEED_SCHEMA, useEnglish } from '../testing/test-setup';
import { ConnectStepComponent } from './connect-step.component';

const CONNECTION: ConnectionResponse = {
  id: 'c-1',
  identity: 'alfresco|https://alfresco.acme.com|admin',
  name: 'Acme Alfresco',
  product: 'Alfresco Content Services',
  version: '7.4.2',
  host: 'alfresco.acme.com',
  readAs: 'admin',
  warnings: [],
};

describe('ConnectStepComponent', () => {
  let store: MappingStore;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({ imports: [ConnectStepComponent], providers: baseProviders() });
    useEnglish();
    store = TestBed.inject(MappingStore);
    store.config.set(CONFIG);
    store.connections.set([CONNECTION]);
    store.loadIdentity(CONNECTION.identity, [], null, [], null);
    store.activeConnectionId.set('c-1');
  });

  it('lists the connections and the add option', async () => {
    const fixture = TestBed.createComponent(ConnectStepComponent);
    fixture.detectChanges();
    const select = fixture.debugElement.query(By.directive(MatSelect)).componentInstance as MatSelect;
    select.open();
    fixture.detectChanges();
    await fixture.whenStable();
    const options = Array.from(document.querySelectorAll('mat-option')).map((option) => option.textContent?.trim());
    expect(options).toEqual(['Acme Alfresco (Alfresco)', 'Add a repository...']);
    expect(fixture.nativeElement.querySelector('[data-testid="product"]').textContent).toContain(
      'Alfresco Content Services 7.4, alfresco.acme.com',
    );
  });

  it('shows N+ and the cap note when a cap is hit', () => {
    store.setSchema({
      ...EMPTY_SCHEMA,
      locations: Array.from({ length: 2000 }, (_, i) => ({
        nodeId: `n${i}`,
        path: `/p${i}`,
        display: `p${i}`,
        depth: 1,
      })),
      caps: [{ cap: 'FOLDERS', limit: 2000, level: 2 }],
    });
    const fixture = TestBed.createComponent(ConnectStepComponent);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="tile-locations"]').textContent).toContain('2000+');
    expect(fixture.nativeElement.textContent).toContain(
      'Only the first 2000 folders were read. Level 2 is incomplete.',
    );
    expect(fixture.nativeElement.querySelector('[data-testid="tile-types"]').textContent).not.toContain('+');
  });

  it('"Review suggested mappings" needs a ticked group', () => {
    store.loadIdentity(CONNECTION.identity, [], SEED_SCHEMA, [], null, [
      { name: 'Contract', origin: 'rules', ticked: false, sources: [], suggestionsDone: false },
    ]);
    const fixture = TestBed.createComponent(ConnectStepComponent);
    fixture.detectChanges();
    const button: HTMLButtonElement = fixture.nativeElement.querySelector('[data-testid="review-suggested"]');
    expect(button.disabled).toBe(true);
    store.tick('Contract');
    fixture.detectChanges();
    expect(button.disabled).toBe(false);
    expect(fixture.nativeElement.querySelector('[data-testid="group-list"]')).not.toBeNull();
  });

  it('highlights the column of the connector in the naming table', () => {
    const fixture = TestBed.createComponent(ConnectStepComponent);
    fixture.detectChanges();
    const active = fixture.nativeElement.querySelectorAll('.gm-naming-table .gm-active');
    expect(Array.from(active).map((cell) => (cell as HTMLElement).textContent?.trim())).toEqual(['Alfresco', 'Folder']);
  });
});
