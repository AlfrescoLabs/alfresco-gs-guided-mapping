import { Injectable, signal } from '@angular/core';
import { groupKey } from '../model/group-names';
import { DraftInit } from './mapping-card.component';

/**
 * Draft cards of step 2: the user's "Add a mapping" drafts and the automatic drafts of suggestion runs. They
 * are not in the store, not saved and not in the undo history until "Done".
 */
@Injectable({ providedIn: 'root' })
export class ReviewDrafts {
  readonly drafts = signal<(DraftInit & { key: number })[]>([]);
  private counter = 0;

  open(draft: DraftInit): void {
    this.counter += 1;
    this.drafts.set([...this.drafts(), { ...draft, key: this.counter }]);
  }

  /** An empty draft for a group of a suggestion run; at most one per group. */
  openFor(targetContentType: string, index: number): void {
    const key = groupKey(targetContentType);
    if (this.drafts().some((draft) => groupKey(draft.targetContentType) === key)) {
      return;
    }
    this.open({ index, source: null, targetContentType, properties: [] });
  }

  close(key: number): void {
    this.drafts.set(this.drafts().filter((draft) => draft.key !== key));
  }

  clear(): void {
    this.drafts.set([]);
  }
}
