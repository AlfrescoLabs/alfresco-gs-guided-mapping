import { inject, Injectable, signal } from '@angular/core';
import { AiAssistant } from '../ai/ai-assistant';
import { ApiService, toApiError } from '../api/api.service';
import { groupKey, listOrder } from '../model/group-names';
import { GroupFlow } from '../state/group-flow';
import { MappingStore } from '../state/mapping-store';
import { ReviewDrafts } from './review-drafts';

const WAIT_MS = 200;

/**
 * Suggestion runs of the Review step. A run takes the ticked groups that are not marked as done (the set,
 * in list order): the rules suggest one card per group, the set is marked as done in the same undo step,
 * then the AI may add cards for groups without a rule card and update the rule cards of the run. A group of
 * the set that still has no card gets one empty draft. Only one run is active at a time; a run waits while
 * another run, an AI call or the AI groups call is active.
 */
@Injectable({ providedIn: 'root' })
export class SuggestionRunner {
  private readonly api = inject(ApiService);
  private readonly store = inject(MappingStore);
  private readonly assistant = inject(AiAssistant);
  private readonly groupFlow = inject(GroupFlow);
  private readonly drafts = inject(ReviewDrafts);

  readonly running = signal(false);
  /** The text key of the last error of the rules call, or null. */
  readonly error = signal<string | null>(null);

  private queued = false;

  /** Asks for a run; requests while a run is active merge into one queued run. */
  request(): Promise<void> {
    if (this.running()) {
      this.queued = true;
      return Promise.resolve();
    }
    return this.start();
  }

  private async start(): Promise<void> {
    this.running.set(true);
    try {
      do {
        this.queued = false;
        await this.waitForIdle();
        await this.run();
      } while (this.queued);
    } finally {
      this.running.set(false);
    }
  }

  private async run(): Promise<void> {
    const connectionId = this.store.activeConnectionId();
    const set = listOrder(this.store.groups()).filter((group) => group.ticked && !group.suggestionsDone);
    if (!connectionId || set.length === 0) {
      return;
    }
    const names = set.map((group) => group.name);
    let mappings;
    try {
      mappings = (await this.api.suggestions(connectionId, { set })).mappings;
      this.error.set(null);
    } catch (error) {
      this.error.set(toApiError(error).textKey);
      return;
    }
    if (this.store.activeConnectionId() !== connectionId) {
      return;
    }
    const { token, ids } = this.store.applySuggestions(mappings, names);
    if (this.store.config()?.ai.available) {
      await this.assistant.suggest(names, ids, () => !this.store.wasUndone(token));
    }
    if (this.store.wasUndone(token)) {
      return;
    }
    const mapped = new Set(this.store.entries().map((entry) => groupKey(entry.mapping.targetContentType)));
    for (const name of names) {
      if (!mapped.has(groupKey(name))) {
        this.drafts.openFor(name, this.store.entries().length);
      }
    }
  }

  private async waitForIdle(): Promise<void> {
    while (this.assistant.busy() || this.groupFlow.working()) {
      await new Promise((resolve) => setTimeout(resolve, WAIT_MS));
    }
  }
}
