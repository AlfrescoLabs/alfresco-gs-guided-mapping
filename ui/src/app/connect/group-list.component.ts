import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { TranslatePipe } from '@ngx-translate/core';
import { findGroup, groupKey, listOrder } from '../model/group-names';
import { Group } from '../model/mapping';
import { GroupFlow } from '../state/group-flow';
import { GroupResult, MappingStore } from '../state/mapping-store';

/** The list shows at most this many groups; ticked, user and AI groups are always shown. */
export const MAX_SHOWN = 30;

/** "Choose what to map" on the Connect step: the proposed groups, to tick, rename, type and delete. */
@Component({
  selector: 'gm-group-list',
  imports: [
    FormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    TranslatePipe,
  ],
  templateUrl: './group-list.component.html',
  styleUrl: './group-list.component.scss',
})
export class GroupListComponent {
  readonly store = inject(MappingStore);
  readonly flow = inject(GroupFlow);

  readonly typed = signal('');
  readonly typeError = signal<string | null>(null);
  /** The key of the group being renamed, and the text of the rename field. */
  readonly renaming = signal<string | null>(null);
  readonly renameText = signal('');
  readonly renameError = signal<string | null>(null);
  /** The key of the group whose untick was refused. */
  readonly untickBlocked = signal<string | null>(null);
  /** Keys of hidden groups that a typed name brought back into the list. */
  private readonly revealed = signal<Set<string>>(new Set());

  /** The groups in list order; rule groups only while the list has fewer than 30 groups. */
  readonly shown = computed(() => {
    const ordered = listOrder(this.store.groups());
    const always = (group: Group) =>
      group.ticked || group.origin !== 'rules' || this.revealed().has(groupKey(group.name));
    let room = Math.max(0, MAX_SHOWN - ordered.filter(always).length);
    return ordered.filter((group) => {
      if (always(group)) {
        return true;
      }
      if (room > 0) {
        room -= 1;
        return true;
      }
      return false;
    });
  });
  readonly leftOut = computed(() => this.store.groups().length - this.shown().length);
  readonly types = computed(() => this.store.schema()?.types ?? []);

  /** The reason why the AI gave no groups: from the last call, else from the configuration. */
  readonly unavailableReason = computed(() => {
    const reason = this.flow.unavailableReason();
    if (reason) {
      return reason;
    }
    const ai = this.store.config()?.ai;
    return ai && !ai.available ? (ai.reason ?? 'not-configured') : null;
  });

  key(group: Group): string {
    return groupKey(group.name);
  }

  hasMappings(group: Group): boolean {
    return this.store.mappingsOf(group.name).length > 0;
  }

  canDelete(group: Group): boolean {
    return !group.ticked && group.origin === 'user' && !this.hasMappings(group);
  }

  onTick(group: Group, ticked: boolean): void {
    this.untickBlocked.set(null);
    if (ticked) {
      this.store.tick(group.name);
      return;
    }
    if (this.store.untick(group.name) === 'blocked') {
      this.untickBlocked.set(groupKey(group.name));
    }
  }

  /** Enter or blur in the type field: an existing group is ticked (and shown), else a new group is added. */
  addTyped(): void {
    const text = this.typed();
    if (text.trim() === '') {
      this.typeError.set(null);
      return;
    }
    const result = this.store.typeGroup(text);
    if (result !== 'ok') {
      this.typeError.set(this.errorKey(result));
      return;
    }
    const group = findGroup(this.store.groups(), text.trim());
    if (group) {
      this.revealed.set(new Set([...this.revealed(), groupKey(group.name)]));
    }
    this.typed.set('');
    this.typeError.set(null);
  }

  startRename(group: Group): void {
    this.renaming.set(groupKey(group.name));
    this.renameText.set(group.name);
    this.renameError.set(null);
  }

  finishRename(group: Group): void {
    if (this.renaming() !== groupKey(group.name)) {
      return;
    }
    const result = this.store.rename(group.name, this.renameText());
    if (result !== 'ok') {
      this.renameError.set(this.errorKey(result));
      return;
    }
    this.renaming.set(null);
    this.renameError.set(null);
  }

  cancelRename(): void {
    this.renaming.set(null);
    this.renameError.set(null);
  }

  remove(group: Group): void {
    this.store.deleteGroup(group.name);
  }

  setType(group: Group, qname: string): void {
    this.store.setRepositoryType(group.name, qname || undefined);
  }

  private errorKey(result: GroupResult): string {
    return result === 'taken' ? 'groups.nameTaken' : 'groups.nameInvalid';
  }
}
