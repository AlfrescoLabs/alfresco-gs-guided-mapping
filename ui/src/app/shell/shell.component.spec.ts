import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { Group } from '../model/mapping';
import { hasMappingGuard, reviewGuard } from '../state/guards';
import { MappingStore } from '../state/mapping-store';
import { baseProviders, CONFIG, EMPTY_SCHEMA, useEnglish } from '../testing/test-setup';
import { ShellComponent, stepOf } from './shell.component';

@Component({ selector: 'gm-blank', template: '' })
class BlankComponent {}

const ROUTES = [
  { path: 'connect', component: BlankComponent },
  { path: 'review', component: BlankComponent, canActivate: [reviewGuard] },
  { path: 'export', component: BlankComponent, canActivate: [hasMappingGuard] },
  { path: '', pathMatch: 'full' as const, redirectTo: 'connect' },
];

const TICKED: Group[] = [{ name: 'Contract', origin: 'rules', ticked: true, sources: [], suggestionsDone: false }];

describe('ShellComponent', () => {
  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({ imports: [ShellComponent], providers: baseProviders(ROUTES) });
    useEnglish();
    TestBed.inject(MappingStore).config.set(CONFIG);
  });

  it('maps a URL to its step', () => {
    expect(stepOf('/review?x=1')).toBe('review');
    expect(stepOf('/')).toBe('connect');
    expect(stepOf('/unknown')).toBe('connect');
  });

  it('selects the step of the route', async () => {
    const store = TestBed.inject(MappingStore);
    store.loadIdentity('id', [], EMPTY_SCHEMA, [], null, TICKED);
    const fixture = TestBed.createComponent(ShellComponent);
    await TestBed.inject(Router).navigateByUrl('/review');
    fixture.detectChanges();
    expect(fixture.componentInstance.selectedIndex()).toBe(1);
    expect(fixture.nativeElement.textContent).toContain('Check the mappings');
  });

  it('does not reach step 2 without a ticked group or a mapping', async () => {
    const store = TestBed.inject(MappingStore);
    store.loadIdentity('id', [], EMPTY_SCHEMA, [], null);
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/review');
    expect(router.url).toBe('/connect');
  });

  it('does not reach step 3 without mappings', async () => {
    const store = TestBed.inject(MappingStore);
    store.loadIdentity('id', [], EMPTY_SCHEMA, [], null, TICKED);
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/export');
    expect(router.url).toBe('/review');
    store.loadIdentity(null, [], null, [], null);
    await router.navigateByUrl('/export');
    expect(router.url).toBe('/connect');
  });

  it('disables undo with an empty history and calls undo on Ctrl+Z', () => {
    const store = TestBed.inject(MappingStore);
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    const undo: HTMLButtonElement = fixture.nativeElement.querySelector('[data-testid="undo"]');
    expect(undo.disabled).toBe(true);
    expect(undo.getAttribute('aria-label')).toBe('Undo');
    const spy = jest.spyOn(store, 'undo');
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'z', ctrlKey: true }));
    expect(spy).toHaveBeenCalledTimes(1);
  });

  it('leaves Ctrl+Z to a text field', () => {
    const store = TestBed.inject(MappingStore);
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    const spy = jest.spyOn(store, 'undo');
    const input = document.createElement('input');
    document.body.appendChild(input);
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'z', ctrlKey: true, bubbles: true }));
    expect(spy).not.toHaveBeenCalled();
    input.remove();
  });
});
