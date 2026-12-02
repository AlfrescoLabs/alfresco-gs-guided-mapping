import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { TranslatePipe } from '@ngx-translate/core';
import { toApiError } from '../api/api.service';
import { ConnectionFlow } from '../state/connection-flow';
import { MappingStore } from '../state/mapping-store';

/** True for http:// base URLs. */
export function isInsecure(baseUrl: string): boolean {
  return /^http:\/\//i.test(baseUrl.trim());
}

/** True when the host of the base URL is a loopback address (inside Docker it is the container itself). */
export function isLoopback(baseUrl: string): boolean {
  try {
    const host = new URL(baseUrl.trim()).hostname.replace(/^\[|\]$/g, '').toLowerCase();
    return host === 'localhost' || host.endsWith('.localhost') || /^127\./.test(host) || host === '::1';
  } catch {
    return false;
  }
}

/** "Add a repository...": name, connector, base URL, user name, password. */
@Component({
  selector: 'gm-add-repository-dialog',
  imports: [
    FormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    TranslatePipe,
  ],
  template: `
    <h2 mat-dialog-title>{{ 'connect.dialog.title' | translate }}</h2>
    <mat-dialog-content>
      <form class="gm-form" (ngSubmit)="save()" id="gm-add-repository">
        <mat-form-field appearance="outline">
          <mat-label>{{ 'connect.dialog.name' | translate }}</mat-label>
          <input
            matInput
            name="name"
            data-testid="name"
            required
            [ngModel]="name()"
            (ngModelChange)="name.set($event)"
          />
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>{{ 'connect.dialog.connector' | translate }}</mat-label>
          <mat-select name="connector" [ngModel]="connector()" (ngModelChange)="connector.set($event)">
            @for (item of connectors(); track item) {
              <mat-option [value]="item">{{ 'connector.' + item | translate }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>{{ 'connect.dialog.baseUrl' | translate }}</mat-label>
          <input
            matInput
            name="baseUrl"
            data-testid="base-url"
            required
            type="url"
            [ngModel]="baseUrl()"
            (ngModelChange)="baseUrl.set($event)"
          />
          @if (loopback()) {
            <mat-hint data-testid="loopback-hint">{{ 'connect.loopbackHint' | translate }}</mat-hint>
          }
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>{{ 'connect.dialog.username' | translate }}</mat-label>
          <input
            matInput
            name="username"
            data-testid="username"
            required
            autocomplete="username"
            [ngModel]="username()"
            (ngModelChange)="username.set($event)"
          />
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>{{ 'connect.dialog.password' | translate }}</mat-label>
          <input
            matInput
            name="password"
            data-testid="password"
            required
            type="password"
            autocomplete="current-password"
            [ngModel]="password()"
            (ngModelChange)="password.set($event)"
          />
        </mat-form-field>
        @if (insecure()) {
          <p class="gm-warning">{{ 'connect.insecureWarning' | translate }}</p>
          <mat-checkbox
            name="insecure"
            data-testid="insecure"
            [ngModel]="insecureConfirmed()"
            (ngModelChange)="insecureConfirmed.set($event)"
          >
            {{ 'connect.insecureConfirm' | translate }}
          </mat-checkbox>
        }
        @if (saving()) {
          <mat-progress-bar mode="indeterminate" [attr.aria-label]="'common.loading' | translate" />
        }
        @if (error(); as key) {
          <p class="gm-error" role="alert" data-testid="error">{{ key | translate }}</p>
        }
      </form>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" mat-dialog-close>{{ 'connect.dialog.cancel' | translate }}</button>
      <button mat-flat-button type="submit" form="gm-add-repository" data-testid="save" [disabled]="!canSave()">
        {{ 'connect.dialog.save' | translate }}
      </button>
    </mat-dialog-actions>
  `,
  styles: `
    .gm-form {
      display: flex;
      flex-direction: column;
      gap: 4px;
      min-width: 360px;
    }
    .gm-warning,
    .gm-error {
      color: var(--mat-sys-error);
    }
  `,
})
export class AddRepositoryDialogComponent {
  private readonly flow = inject(ConnectionFlow);
  private readonly store = inject(MappingStore);
  private readonly ref = inject(MatDialogRef<AddRepositoryDialogComponent>);

  readonly connectors = computed(() => {
    const ids = (this.store.config()?.connectors ?? []).map((item) => item.id);
    return ids.length ? ids : ['alfresco'];
  });
  readonly name = signal('');
  readonly connector = signal('alfresco');
  readonly baseUrl = signal('');
  readonly username = signal('');
  readonly password = signal('');
  readonly insecureConfirmed = signal(false);
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);

  readonly insecure = computed(() => isInsecure(this.baseUrl()));
  readonly loopback = computed(() => isLoopback(this.baseUrl()));
  readonly canSave = computed(
    () =>
      !this.saving() &&
      this.name().trim() !== '' &&
      this.baseUrl().trim() !== '' &&
      this.username().trim() !== '' &&
      this.password() !== '' &&
      (!this.insecure() || this.insecureConfirmed()),
  );

  async save(): Promise<void> {
    if (!this.canSave()) {
      return;
    }
    this.saving.set(true);
    this.error.set(null);
    try {
      await this.flow.add({
        name: this.name().trim(),
        connector: this.connector(),
        baseUrl: this.baseUrl().trim(),
        username: this.username().trim(),
        password: this.password(),
        allowInsecureHttp: this.insecure() && this.insecureConfirmed(),
      });
      this.password.set('');
      this.ref.close(true);
    } catch (error) {
      this.error.set(toApiError(error).textKey);
    } finally {
      this.saving.set(false);
    }
  }
}
