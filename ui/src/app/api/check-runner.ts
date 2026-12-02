import { effect, inject, Injectable, signal, untracked } from '@angular/core';
import { MappingStore } from '../state/mapping-store';
import { ApiService } from './api.service';

export type CheckMode = 'review' | 'export';

/** Runs /api/check 500 ms after the last change, and keeps only the newest answer. */
@Injectable({ providedIn: 'root' })
export class CheckRunner {
  static readonly DEBOUNCE_MS = 500;

  private readonly store = inject(MappingStore);
  private readonly api = inject(ApiService);

  readonly mode = signal<CheckMode | null>(null);
  readonly pending = signal(false);
  readonly error = signal<string | null>(null);
  /** Accepted flags that the last new sample reset (shown with export.resetFlags); 0 after "Take a new sample". */
  readonly resetCount = signal(0);

  private timer: ReturnType<typeof setTimeout> | null = null;
  private latestSent = -1;

  constructor() {
    effect(() => {
      this.store.revision();
      const mode = this.mode();
      if (mode) {
        untracked(() => this.schedule());
      }
    });
  }

  /** Called by the routes: review on step 2, export on step 3, null elsewhere. */
  setMode(mode: CheckMode | null): void {
    this.mode.set(mode);
  }

  /** Runs a check now (for example on entering the export step). */
  runNow(): Promise<void> {
    this.clearTimer();
    return this.run();
  }

  /** "Take a new sample": the new sample becomes the baseline, so it never resets accepted flags. */
  async takeNewSample(): Promise<void> {
    const connectionId = this.store.activeConnectionId();
    if (!connectionId) {
      return;
    }
    const sample = await this.api.sample(connectionId);
    this.store.setBaseline(sample.sampleId);
    this.resetCount.set(0);
    await this.runNow();
  }

  private schedule(): void {
    this.clearTimer();
    this.pending.set(true);
    this.timer = setTimeout(() => {
      this.timer = null;
      void this.run();
    }, CheckRunner.DEBOUNCE_MS);
  }

  private clearTimer(): void {
    if (this.timer) {
      clearTimeout(this.timer);
      this.timer = null;
    }
  }

  private async run(): Promise<void> {
    const mode = this.mode();
    const connectionId = this.store.activeConnectionId();
    if (!mode || !connectionId || !this.store.schema()) {
      this.pending.set(false);
      return;
    }
    const revision = this.store.revision();
    this.latestSent = revision;
    this.pending.set(true);
    try {
      const response = await this.api.check({
        connectionId,
        revision,
        mode,
        baselineSampleId: this.store.baselineSampleId(),
        earlierSources: this.store.earlierSources(),
        state: this.store.workingState(),
      });
      if (response.revision < this.latestSent) {
        return;
      }
      if (response.resetAcceptedFlags.length > 0) {
        this.store.dropAcceptedFlags(response.resetAcceptedFlags);
        this.store.setBaseline(response.sampleId);
        this.resetCount.set(response.resetAcceptedFlags.length);
      } else if (this.store.baselineSampleId() === null && response.sampleId !== null) {
        this.store.setBaseline(response.sampleId);
      }
      this.store.checkResult.set(response);
      this.error.set(null);
    } catch (error) {
      if (revision >= this.latestSent) {
        this.error.set((error as { textKey?: string }).textKey ?? 'error.unknown');
      }
    } finally {
      if (revision >= this.latestSent && !this.timer) {
        this.pending.set(false);
      }
    }
  }
}
