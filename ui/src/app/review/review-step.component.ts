import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatChipsModule } from '@angular/material/chips';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import { AiAssistant } from '../ai/ai-assistant';
import { ApiService, toApiError } from '../api/api.service';
import { Entry } from '../model/mapping';
import { MappingStore } from '../state/mapping-store';
import { DraftInit, MappingCardComponent } from './mapping-card.component';
import { ReviewDrafts } from './review-drafts';

type Item = { kind: 'entry'; entry: Entry; index: number } | { kind: 'draft'; draft: DraftInit & { key: number } };

/** Step 2: the mapping cards, "Accept all suggestions", "Add a mapping" and the template chips. */
@Component({
  selector: 'gm-review-step',
  imports: [MatButtonModule, MatCardModule, MatChipsModule, MatTooltipModule, MappingCardComponent, TranslatePipe],
  templateUrl: './review-step.component.html',
  styleUrl: './review-step.component.scss',
})
export class ReviewStepComponent implements OnInit {
  readonly store = inject(MappingStore);
  private readonly api = inject(ApiService);
  private readonly drafts = inject(ReviewDrafts);
  private readonly router = inject(Router);
  private readonly assistant = inject(AiAssistant);

  readonly templates = ['contracts', 'invoices', 'hrFiles'];
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);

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
    void this.suggestOnce();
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

  /** On the first entry with no mappings, the rule suggestions are requested once per schema read. */
  private async suggestOnce(): Promise<void> {
    const connectionId = this.store.activeConnectionId();
    if (!connectionId || this.store.entries().length > 0 || this.store.suggestionsRequested()) {
      return;
    }
    this.store.suggestionsRequested.set(true);
    this.loading.set(true);
    try {
      const response = await this.api.suggestions(connectionId);
      if (this.store.entries().length === 0) {
        this.store.applySuggestions(response.mappings);
      }
      // When a model is available, it may add or improve suggestions.
      if (this.store.config()?.ai.available) {
        void this.assistant.suggest();
      }
    } catch (error) {
      this.error.set(toApiError(error).textKey);
      this.store.suggestionsRequested.set(false);
    } finally {
      this.loading.set(false);
    }
  }
}
