import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslatePipe } from '@ngx-translate/core';
import { toApiError } from '../api/api.service';
import { ConnectionFlow } from '../state/connection-flow';
import { ConnectionDescriptor } from '../state/local-persistence';
import { isInsecure } from './add-repository-dialog.component';

/** "Sign in again" after a reload or a session timeout: only the password is asked; the mappings stay. */
@Component({
  selector: 'gm-reauth-dialog',
  imports: [
    FormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    TranslatePipe,
  ],
  template: `
    <h2 mat-dialog-title>{{ 'connect.reauth.title' | translate }}</h2>
    <mat-dialog-content>
      <form (ngSubmit)="save()" id="gm-reauth">
        <p>{{ 'connect.reauth.text' | translate: { name: descriptor.name } }}</p>
        <mat-form-field appearance="outline">
          <mat-label>{{ 'connect.dialog.password' | translate }}</mat-label>
          <input
            matInput
            name="password"
            data-testid="password"
            type="password"
            autocomplete="current-password"
            [ngModel]="password()"
            (ngModelChange)="password.set($event)"
          />
        </mat-form-field>
        @if (insecure) {
          <mat-checkbox name="insecure" [ngModel]="insecureConfirmed()" (ngModelChange)="insecureConfirmed.set($event)">
            {{ 'connect.insecureConfirm' | translate }}
          </mat-checkbox>
        }
        @if (error(); as key) {
          <p class="gm-error" role="alert">{{ key | translate }}</p>
        }
      </form>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" mat-dialog-close>{{ 'connect.dialog.cancel' | translate }}</button>
      <button mat-flat-button type="submit" form="gm-reauth" data-testid="save" [disabled]="!canSave()">
        {{ 'connect.dialog.save' | translate }}
      </button>
    </mat-dialog-actions>
  `,
  styles: `
    .gm-error {
      color: var(--mat-sys-error);
    }
  `,
})
export class ReauthDialogComponent {
  readonly descriptor = inject<ConnectionDescriptor>(MAT_DIALOG_DATA);
  private readonly flow = inject(ConnectionFlow);
  private readonly ref = inject(MatDialogRef<ReauthDialogComponent>);

  readonly insecure = isInsecure(this.descriptor.baseUrl);
  readonly password = signal('');
  readonly insecureConfirmed = signal(false);
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);
  readonly canSave = computed(
    () => !this.saving() && this.password() !== '' && (!this.insecure || this.insecureConfirmed()),
  );

  async save(): Promise<void> {
    if (!this.canSave()) {
      return;
    }
    this.saving.set(true);
    this.error.set(null);
    try {
      await this.flow.reauth(this.descriptor, this.password(), this.insecure && this.insecureConfirmed());
      this.password.set('');
      this.ref.close(true);
    } catch (error) {
      this.error.set(toApiError(error).textKey);
    } finally {
      this.saving.set(false);
    }
  }
}
