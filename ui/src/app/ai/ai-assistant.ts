import { inject, Injectable, signal } from '@angular/core';
import { TranslateService } from '@ngx-translate/core';
import { ApiService, toApiError } from '../api/api.service';
import { AiRequest, AiResponse, AiTurn } from '../model/api';
import { WorkingMapping } from '../model/mapping';
import { AiMode, MappingStore } from '../state/mapping-store';

/** A deletion by the AI that the user can undo with "Restore". */
export interface AiDeletion {
  mapping: WorkingMapping;
  index: number;
  restored: boolean;
}

/** What one suggest call did, for the suggestion runner. */
export type SuggestOutcome = 'applied' | 'dropped' | 'failed' | 'unavailable';

export interface ChatEntry {
  role: 'user' | 'assistant';
  text: string;
  /** Translated notes: dropped, invalid and "not sure" lines. */
  notes: string[];
  deletions: AiDeletion[];
}

/** Talks to the AI helper and applies its operations through the store (one undo step per response). */
@Injectable({ providedIn: 'root' })
export class AiAssistant {
  private readonly api = inject(ApiService);
  private readonly store = inject(MappingStore);
  private readonly translate = inject(TranslateService);

  readonly chat = signal<ChatEntry[]>([]);
  readonly busy = signal(false);

  clear(): void {
    this.chat.set([]);
  }

  /**
   * Asks the AI for suggestions for the groups of {@code set}; {@code runMappingIds} are the cards it may
   * update. {@code isCurrent} is checked before the answer is applied: a stale answer adds nothing.
   */
  async suggest(
    set: string[] = [],
    runMappingIds: string[] = [],
    isCurrent: () => boolean = () => true,
  ): Promise<SuggestOutcome> {
    return this.run(null, set, runMappingIds, isCurrent);
  }

  /** The chip "Suggest more mappings": adds only, for the ticked groups that have no mapping. */
  suggestMore(): Promise<SuggestOutcome> {
    const set = this.store
      .groups()
      .filter((group) => group.ticked && this.store.mappingsOf(group.name).length === 0)
      .map((group) => group.name);
    return set.length === 0 ? Promise.resolve('dropped') : this.suggest(set, []);
  }

  async send(message: string): Promise<void> {
    const text = message.trim();
    if (!text) {
      return;
    }
    await this.run(text, [], [], () => true);
  }

  restore(deletion: AiDeletion): void {
    if (deletion.restored) {
      return;
    }
    this.store.restoreDeleted(deletion.mapping, deletion.index);
    deletion.restored = true;
    this.chat.set([...this.chat()]);
  }

  private async run(
    message: string | null,
    set: string[],
    runMappingIds: string[],
    isCurrent: () => boolean,
  ): Promise<SuggestOutcome> {
    const connectionId = this.store.activeConnectionId();
    if (!connectionId || this.busy()) {
      return 'failed';
    }
    const history: AiTurn[] = this.chat().map((entry) => ({ role: entry.role, text: entry.text }));
    if (message !== null) {
      this.push({ role: 'user', text: message, notes: [], deletions: [] });
    }
    const request: AiRequest = {
      connectionId,
      revision: this.store.revision(),
      state: this.store.workingState(),
      mappingRevs: this.store.mappingRevs(),
      flags: this.openFlags(),
      ...(message === null ? { set, runMappingIds } : {}),
    };
    this.busy.set(true);
    try {
      const response =
        message === null ? await this.api.aiSuggest(request) : await this.api.aiChat({ ...request, message, history });
      if (!isCurrent()) {
        return 'dropped';
      }
      const mode: AiMode = message === null ? { kind: 'suggest', set } : { kind: 'chat' };
      return this.answer(response, request.mappingRevs, mode);
    } catch (error) {
      if (!isCurrent()) {
        return 'dropped';
      }
      this.push({
        role: 'assistant',
        text: this.translate.instant(toApiError(error).textKey),
        notes: [],
        deletions: [],
      });
      return 'failed';
    } finally {
      this.busy.set(false);
    }
  }

  private answer(response: AiResponse, revs: Record<string, number>, mode: AiMode): SuggestOutcome {
    if (!response.available) {
      const reason = this.translate.instant('ai.reason.' + (response.reason ?? 'unreachable'));
      this.push({
        role: 'assistant',
        text: this.translate.instant('ai.unavailable', { reason }),
        notes: [],
        deletions: [],
      });
      return 'unavailable';
    }
    const applied = this.store.applyAiOperations(response.operations, revs, mode);
    const notes: string[] = [];
    if (applied.dropped.length > 0) {
      notes.push(this.translate.instant('ai.dropped', { count: applied.dropped.length }));
    }
    for (const group of applied.droppedGroups) {
      notes.push(this.translate.instant('ai.droppedGroup', { group }));
    }
    for (const invalid of response.invalid) {
      notes.push(this.translate.instant('ai.invalid', { detail: this.translate.instant(invalid.textKey) }));
    }
    for (const doubt of response.notSure) {
      notes.push(this.translate.instant('ai.notSure.' + doubt.signal));
    }
    const deletions = applied.deleted.map((item) => ({ ...item, restored: false }));
    for (const deletion of deletions) {
      notes.push(
        this.translate.instant('ai.deleted', { target: deletion.mapping.targetContentType, index: deletion.index + 1 }),
      );
    }
    this.push({ role: 'assistant', text: response.reply ?? '', notes, deletions });
    return 'applied';
  }

  /** The open flags of the last check, with the id of their mapping, so "Explain the flags" works. */
  private openFlags(): AiRequest['flags'] {
    const result = this.store.checkResult();
    if (!result) {
      return [];
    }
    return result.mappings.flatMap((mapping) =>
      mapping.flags
        .filter((flag) => !flag.accepted)
        .map((flag) => ({
          mappingId: mapping.id,
          code: flag.code,
          textKey: flag.textKey,
          params: flag.params,
          text: this.translate.instant(flag.textKey, flag.params),
        })),
    );
  }

  private push(entry: ChatEntry): void {
    this.chat.set([...this.chat(), entry]);
  }
}
