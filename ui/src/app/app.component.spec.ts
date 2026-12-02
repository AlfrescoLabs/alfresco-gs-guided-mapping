import { TestBed } from '@angular/core/testing';
import { AppComponent } from './app.component';
import { baseProviders, useEnglish } from './testing/test-setup';

describe('AppComponent', () => {
  it('renders the shell with the title', () => {
    TestBed.configureTestingModule({ imports: [AppComponent], providers: baseProviders() });
    useEnglish();
    const fixture = TestBed.createComponent(AppComponent);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('h1').textContent).toContain('Guided mapping');
  });
});
