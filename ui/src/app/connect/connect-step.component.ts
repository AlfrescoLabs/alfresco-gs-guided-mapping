import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatDialog } from '@angular/material/dialog';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { Router } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import { toApiError } from '../api/api.service';
import { CapHit, ConnectionResponse } from '../model/api';
import { ConnectionFlow } from '../state/connection-flow';
import { ConnectionDescriptor } from '../state/local-persistence';
import { MappingStore } from '../state/mapping-store';
import { AddRepositoryDialogComponent } from './add-repository-dialog.component';
import { GroupListComponent } from './group-list.component';
import { ReauthDialogComponent } from './reauth-dialog.component';

export const ADD_OPTION = '__add__';
const REAUTH_PREFIX = '__reauth__:';

export interface Tile {
  key: 'locations' | 'types' | 'properties' | 'labels';
  count: number;
  capped: boolean;
}

/** Step 1: pick or add a repository, read its schema, show the four counts and choose what to map. */
@Component({
  selector: 'gm-connect-step',
  imports: [
    FormsModule,
    GroupListComponent,
    MatButtonModule,
    MatCardModule,
    MatExpansionModule,
    MatFormFieldModule,
    MatIconModule,
    MatProgressBarModule,
    MatSelectModule,
    TranslatePipe,
  ],
  templateUrl: './connect-step.component.html',
  styleUrl: './connect-step.component.scss',
})
export class ConnectStepComponent {
  readonly store = inject(MappingStore);
  private readonly flow = inject(ConnectionFlow);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);

  readonly addOption = ADD_OPTION;
  readonly reading = signal(false);
  readonly error = signal<string | null>(null);
  readonly reauthList = signal<ConnectionDescriptor[]>([]);

  readonly selected = computed(() => this.store.activeConnectionId() ?? '');
  readonly connection = computed(() => this.store.activeConnection());
  readonly namingColumn = computed(() => {
    const connection = this.connection();
    const connectors = this.store.config()?.connectors ?? [];
    return connectors.find((item) => connection && item.id === connectorOf(connection))?.namingColumn ?? 'alfresco';
  });
  readonly namingColumns = computed(() => {
    const rows = this.store.config()?.namingTable ?? [];
    return rows.length ? Object.keys(rows[0].values) : [];
  });

  readonly tiles = computed<Tile[] | null>(() => {
    const schema = this.store.schema();
    if (!schema) {
      return null;
    }
    const capped = (cap: CapHit['cap']) => schema.caps.some((hit) => hit.cap === cap);
    return [
      { key: 'locations', count: schema.locations.length, capped: capped('FOLDERS') },
      { key: 'types', count: schema.types.length, capped: false },
      { key: 'properties', count: schema.properties.length, capped: false },
      {
        key: 'labels',
        count: schema.tags.length + schema.categories.length,
        capped: capped('TAGS') || capped('CATEGORIES'),
      },
    ];
  });
  readonly caps = computed(() => this.store.schema()?.caps ?? []);
  /** "Review suggested mappings" needs at least one ticked group. */
  readonly canReview = computed(() => this.store.groups().some((group) => group.ticked));

  constructor() {
    this.refreshReauth();
  }

  reauthValue(descriptor: ConnectionDescriptor): string {
    return REAUTH_PREFIX + descriptor.identity;
  }

  async onSelect(value: string): Promise<void> {
    this.error.set(null);
    if (value === ADD_OPTION) {
      this.openAdd();
      return;
    }
    if (value.startsWith(REAUTH_PREFIX)) {
      const descriptor = this.reauthList().find((item) => REAUTH_PREFIX + item.identity === value);
      if (descriptor) {
        this.openReauth(descriptor);
      }
      return;
    }
    const connection = this.store.connections().find((item) => item.id === value);
    if (connection) {
      this.flow.select(connection);
    }
  }

  async read(): Promise<void> {
    this.reading.set(true);
    this.error.set(null);
    try {
      await this.flow.readSchema();
    } catch (error) {
      this.error.set(toApiError(error).textKey);
    } finally {
      this.reading.set(false);
    }
  }

  review(): void {
    void this.router.navigate(['/review']);
  }

  async disconnect(): Promise<void> {
    await this.flow.disconnect();
    this.refreshReauth();
  }

  productLine(connection: ConnectionResponse): { product: string; version: string; host: string } {
    const [major, minor] = connection.version.split('.');
    return {
      product: connection.product,
      version: minor === undefined ? major : `${major}.${minor}`,
      host: connection.host,
    };
  }

  private openAdd(): void {
    this.dialog
      .open(AddRepositoryDialogComponent, { width: '480px' })
      .afterClosed()
      .subscribe(() => this.refreshReauth());
  }

  private openReauth(descriptor: ConnectionDescriptor): void {
    this.dialog
      .open(ReauthDialogComponent, { width: '440px', data: descriptor })
      .afterClosed()
      .subscribe(() => this.refreshReauth());
  }

  private refreshReauth(): void {
    this.reauthList.set(this.flow.signInAgain());
  }
}

function connectorOf(connection: ConnectionResponse): string {
  return connection.identity.split('|')[0];
}
