import { Injectable, signal } from '@angular/core';
import { DraftInit } from './mapping-card.component';

/** Draft cards of step 2. They are not in the store and not in the undo history until "Done". */
@Injectable({ providedIn: 'root' })
export class ReviewDrafts {
  readonly drafts = signal<(DraftInit & { key: number })[]>([]);
  private counter = 0;

  open(draft: DraftInit): void {
    this.counter += 1;
    this.drafts.set([...this.drafts(), { ...draft, key: this.counter }]);
  }

  close(key: number): void {
    this.drafts.set(this.drafts().filter((draft) => draft.key !== key));
  }

  clear(): void {
    this.drafts.set([]);
  }
}
