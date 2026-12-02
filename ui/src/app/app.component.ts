import { Component, inject, OnInit } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { ApiService } from './api/api.service';
import { ReauthDialogComponent } from './connect/reauth-dialog.component';
import { ShellComponent } from './shell/shell.component';
import { ConnectionFlow } from './state/connection-flow';
import { LocalPersistence } from './state/local-persistence';
import { MappingStore } from './state/mapping-store';

@Component({
  selector: 'gm-root',
  imports: [ShellComponent],
  template: `<gm-shell />`,
})
export class AppComponent implements OnInit {
  private readonly flow = inject(ConnectionFlow);
  private readonly api = inject(ApiService);
  private readonly store = inject(MappingStore);
  private readonly persistence = inject(LocalPersistence);
  private readonly dialog = inject(MatDialog);
  private reauthOpen = false;

  ngOnInit(): void {
    void this.flow.init();
    this.api.signInNeeded.subscribe(() => this.openReauth());
  }

  /** The session ended or the server lost the connection: ask for the password of the active identity. */
  private openReauth(): void {
    const identity = this.store.identity();
    const descriptor = this.persistence.descriptors().find((item) => item.identity === identity);
    if (!descriptor || this.reauthOpen) {
      return;
    }
    this.reauthOpen = true;
    this.store.activeConnectionId.set(null);
    this.dialog
      .open(ReauthDialogComponent, { width: '440px', data: descriptor })
      .afterClosed()
      .subscribe(() => (this.reauthOpen = false));
  }
}
