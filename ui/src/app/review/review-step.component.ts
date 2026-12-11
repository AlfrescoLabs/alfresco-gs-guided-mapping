import { Component, computed, inject, OnInit } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatChipsModule } from '@angular/material/chips';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Router } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import { Entry } from '../model/mapping';
import { MappingStore } from '../state/mapping-store';
import { DraftInit, MappingCardComponent } from './mapping-card.component';
import { ReviewDrafts } from './review-drafts';
import { SuggestionRunner } from './suggestion-runner';

type Item = { kind: 'entry'; entry: Entry; index: number } | { kind: 'draft'; draft: DraftInit & { key: number } };

/** Step 2: the mapping cards, "Accept all suggestions" and "Add a mapping". Each opening starts a suggestion run. */
@Component({
  selector: 'gm-review-step',
  imports: [MatButtonModule, MatCardModule, MatChipsModule, MatProgressBarModule, MappingCardComponent, TranslatePipe],
  templateUrl: './review-step.component.html',
  styleUrl: './review-step.component.scss',
})
export class ReviewStepComponent implements OnInit {
  readonly store = inject(MappingStore);
  private readonly drafts = inject(ReviewDrafts);
  private readonly router = inject(Router);
  readonly runner = inject(SuggestionRunner);

  readonly hasSuggested = computed(() => this.store.entries().some((entry) => entry.mapping.status === 'suggested'));

  /** Cards in order, with each draft placed at its position. */
  readonly items = computed<Item[]>(() => {
    const entries = this.store.entries();
    const drafts = this.drafts.drafts();
    const items: Item[] = [];
    entries.forEach((entry, index) => {
      drafts.filter((draft) => draft.index === index).forEach((draft) => items.push({ kind: 'draft', draft }));
      items.push({ kind: 'entry', entry, index });
    });
    drafts.filter((draft) => draft.index >= entries.length).forEach((draft) => items.push({ kind: 'draft', draft }));
    return items;
  });

  ngOnInit(): void {
    void this.runner.request();
  }

  check(index: number) {
    return this.store.checkResult()?.mappings.find((item) => item.index === index) ?? null;
  }

  acceptAll(): void {
    this.store.acceptAll();
  }

  add(): void {
    this.drafts.open({ index: this.store.entries().length, source: null, targetContentType: '', properties: [] });
  }

  closeDraft(key: number): void {
    this.drafts.close(key);
  }

  next(): void {
    void this.router.navigate(['/export']);
  }
}
