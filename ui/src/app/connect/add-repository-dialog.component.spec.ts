import { TestBed } from '@angular/core/testing';
import { MatDialogRef } from '@angular/material/dialog';
import { ApiError } from '../api/api.service';
import { ConnectionFlow } from '../state/connection-flow';
import { baseProviders, useEnglish } from '../testing/test-setup';
import { AddRepositoryDialogComponent, isLoopback } from './add-repository-dialog.component';

describe('AddRepositoryDialogComponent', () => {
  const flow = { add: jest.fn() };

  beforeEach(() => {
    flow.add.mockReset();
    TestBed.configureTestingModule({
      imports: [AddRepositoryDialogComponent],
      providers: [
        ...baseProviders(),
        { provide: ConnectionFlow, useValue: flow },
        { provide: MatDialogRef, useValue: { close: jest.fn() } },
      ],
    });
    useEnglish();
  });

  function fill(component: AddRepositoryDialogComponent, baseUrl: string): void {
    component.name.set('Local');
    component.baseUrl.set(baseUrl);
    component.username.set('admin');
    component.password.set('secret');
  }

  it('needs the checkbox for http://', () => {
    const fixture = TestBed.createComponent(AddRepositoryDialogComponent);
    fill(fixture.componentInstance, 'http://alfresco.acme.com');
    fixture.detectChanges();
    const save: HTMLButtonElement = fixture.nativeElement.querySelector('[data-testid="save"]');
    expect(save.disabled).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('I understand that the password is sent without encryption');
    fixture.componentInstance.insecureConfirmed.set(true);
    fixture.detectChanges();
    expect(save.disabled).toBe(false);
  });

  it('shows the loopback hint', () => {
    expect(isLoopback('http://localhost:8080')).toBe(true);
    expect(isLoopback('https://127.0.0.1')).toBe(true);
    expect(isLoopback('https://alfresco.acme.com')).toBe(false);
    const fixture = TestBed.createComponent(AddRepositoryDialogComponent);
    fill(fixture.componentInstance, 'http://localhost:8080');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="loopback-hint"]').textContent).toContain(
      'Inside Docker, use host.docker.internal',
    );
  });

  it('shows the generic text of a sign-in failure', async () => {
    flow.add.mockRejectedValue(new ApiError(401, { code: 'SIGN_IN_FAILED', textKey: 'error.signInFailed' }));
    const fixture = TestBed.createComponent(AddRepositoryDialogComponent);
    fill(fixture.componentInstance, 'https://alfresco.acme.com');
    await fixture.componentInstance.save();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="error"]').textContent).toContain('Sign-in failed');
    expect(flow.add).toHaveBeenCalledWith(
      expect.objectContaining({ allowInsecureHttp: false, baseUrl: 'https://alfresco.acme.com' }),
    );
  });
});
