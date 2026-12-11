import { inject, Injectable, signal } from '@angular/core';
import { ApiService, toApiError } from '../api/api.service';
import { MappingStore } from './mapping-store';

/**
 * The groups of the "Choose what to map" section: after each schema read, the rule groups, then the AI
 * groups when the AI is available. A root service, so a result that arrives after the user left the Connect
 * step is still added. A result for another connection or an older schema read is dropped.
 */
@Injectable({ providedIn: 'root' })
export class GroupFlow {
  private readonly api = inject(ApiService);
  private readonly store = inject(MappingStore);

  /** True while the AI groups call runs. */
  readonly working = signal(false);
  /** The reason why the AI gave no groups (an AiReason), or null. */
  readonly unavailableReason = signal<string | null>(null);
  readonly dropped = signal<{ name: string; textKey: string }[]>([]);
  readonly trimmed = signal(false);
  /** The text key of an error of the rule groups call, or null. */
  readonly error = signal<string | null>(null);

  private readId = 0;

  /** Clears the status, for example when the connection changes. */
  reset(): void {
    this.readId += 1;
    this.working.set(false);
    this.unavailableReason.set(null);
    this.dropped.set([]);
    this.trimmed.set(false);
    this.error.set(null);
  }

  async afterSchemaRead(): Promise<void> {
    const connectionId = this.store.activeConnectionId();
    if (!connectionId) {
      return;
    }
    this.reset();
    const readId = this.readId;
    const current = () => this.readId === readId && this.store.activeConnectionId() === connectionId;
    try {
      const rules = await this.api.groups(connectionId);
      if (!current()) {
        return;
      }
      this.store.setRuleGroups(rules.groups);
    } catch (error) {
      if (current()) {
        this.error.set(toApiError(error).textKey);
      }
      return;
    }
    const ai = this.store.config()?.ai;
    if (!ai?.available) {
      this.unavailableReason.set(ai?.reason ?? 'not-configured');
      return;
    }
    this.working.set(true);
    try {
      const response = await this.api.aiGroups({ connectionId, groups: this.store.groups() });
      if (!current()) {
        return;
      }
      if (!response.available) {
        this.unavailableReason.set(response.reason ?? 'unreachable');
        return;
      }
      this.store.addAiGroups(response.groups);
      this.dropped.set(response.dropped);
      this.trimmed.set(response.trimmed);
    } catch {
      if (current()) {
        this.unavailableReason.set('unreachable');
      }
    } finally {
      if (current()) {
        this.working.set(false);
      }
    }
  }
}
