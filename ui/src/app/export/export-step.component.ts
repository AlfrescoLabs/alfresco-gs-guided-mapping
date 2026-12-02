import { Component, computed, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Router } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import { ApiService, toApiError } from '../api/api.service';
import { CheckRunner } from '../api/check-runner';
import { CountView, Flag, MappingCheck } from '../model/api';
import { userRows } from '../model/mapping';
import { formatEstimate, formatIndexCount } from '../model/format';
import { MappingStore } from '../state/mapping-store';
import { ReviewDrafts } from '../review/review-drafts';
import { actionEffect, FlagButton, flagButtons } from './flag-actions';

/** Step 3: counts, flags with their actions, the preview, and the download. */
@Component({
  selector: 'gm-export-step',
  imports: [MatButtonModule, MatCardModule, MatProgressBarModule, TranslatePipe],
  templateUrl: './export-step.component.html',
  styleUrl: './export-step.component.scss',
})
export class ExportStepComponent implements OnInit, OnDestroy {
  readonly store = inject(MappingStore);
  readonly runner = inject(CheckRunner);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  private readonly drafts = inject(ReviewDrafts);

  readonly error = signal<{ key: string; params: Record<string, unknown> } | null>(null);
  readonly cooldown = signal(0);
  readonly downloading = signal(false);
  private timer: ReturnType<typeof setInterval> | null = null;

  readonly result = computed(() => this.store.checkResult());
  readonly openFlags = computed(() => this.result()?.openFlags ?? null);
  readonly canDownload = computed(
    () => this.openFlags() === 0 && !this.runner.pending() && !this.downloading() && this.store.entries().length > 0,
  );
  readonly cards = computed(() =>
    this.store.entries().map((entry, index) => ({
      entry,
      index,
      check: this.result()?.mappings.find((item) => item.index === index) ?? null,
    })),
  );

  ngOnInit(): void {
    void this.runner.runNow();
  }

  ngOnDestroy(): void {
    if (this.timer) {
      clearInterval(this.timer);
    }
  }

  buttons(flag: Flag): FlagButton[] {
    return flagButtons(flag, this.store.schema());
  }

  /** The count line of a card, as a text key and its parameters. */
  countText(count: CountView | null): { key: string; params: Record<string, string> } | null {
    if (!count) {
      return null;
    }
    const sample = String(count.sampleSize);
    if (count.index !== undefined && count.index !== null) {
      return { key: 'export.count.index', params: { count: formatIndexCount(count.index) } };
    }
    if (count.unavailable) {
      return { key: 'export.countUnavailable', params: {} };
    }
    if (!count.estimate) {
      return { key: 'export.count.none', params: { sample } };
    }
    return { key: 'export.count.estimate', params: { count: formatEstimate(count.estimate), sample } };
  }

  estimateAfterUnavailable(count: CountView | null): { key: string; params: Record<string, string> } | null {
    if (!count?.unavailable || count.estimate === undefined || count.estimate === null) {
      return null;
    }
    return count.estimate === 0
      ? { key: 'export.count.none', params: { sample: String(count.sampleSize) } }
      : {
          key: 'export.count.estimate',
          params: { count: formatEstimate(count.estimate), sample: String(count.sampleSize) },
        };
  }

  badge(check: MappingCheck | null): { key: string; params: Record<string, string> } | null {
    if (!check) {
      return null;
    }
    return check.status === 'ready'
      ? { key: 'export.badge.ready', params: {} }
      : { key: 'export.badge.toResolve', params: { count: String(check.openCount) } };
  }

  open(flags: Flag[]): Flag[] {
    return flags.filter((flag) => !flag.accepted);
  }

  act(localKey: string, flag: Flag, action: string): void {
    const effect = actionEffect(action, flag);
    switch (effect.kind) {
      case 'accept':
        this.store.accept(localKey);
        break;
      case 'acceptFlag':
        this.store.acceptFlag(localKey, flag);
        break;
      case 'removeProperty':
        this.store.removePropertyRows(localKey, effect.property);
        break;
      case 'removeRow':
        this.store.removeLaterDuplicateRow(localKey, effect.targetProperty);
        break;
      case 'newId':
        this.store.newId(localKey);
        break;
      case 'delete':
        this.store.deleteMapping(localKey);
        break;
      case 'toDraft': {
        const moved = this.store.toDraft(localKey);
        if (moved) {
          this.drafts.open({
            index: moved.index,
            source: effect.clear === 'source' ? null : moved.mapping.source,
            targetContentType: effect.clear === 'target' ? '' : moved.mapping.targetContentType,
            properties: userRows(moved.mapping),
          });
          void this.router.navigate(['/review']);
        }
        break;
      }
      case 'none':
        break;
    }
  }

  async newSample(): Promise<void> {
    this.error.set(null);
    try {
      await this.runner.takeNewSample();
    } catch (error) {
      const apiError = toApiError(error);
      if (apiError.code === 'SAMPLE_COOLDOWN') {
        this.startCooldown(apiError.body.retryAfterSeconds ?? 60);
      } else {
        this.error.set({ key: apiError.textKey, params: {} });
      }
    }
  }

  back(): void {
    void this.router.navigate(['/review']);
  }

  async download(): Promise<void> {
    const connectionId = this.store.activeConnectionId();
    if (!connectionId || !this.canDownload()) {
      return;
    }
    this.downloading.set(true);
    this.error.set(null);
    try {
      const file = await this.api.export({
        connectionId,
        revision: this.store.revision(),
        baselineSampleId: this.store.baselineSampleId(),
        earlierSources: this.store.earlierSources(),
        state: this.store.workingState(),
      });
      save(file.fileName, file.text);
    } catch (error) {
      const apiError = toApiError(error);
      this.error.set({ key: apiError.textKey, params: { flags: apiError.body.openFlags ?? 0 } });
      void this.runner.runNow();
    } finally {
      this.downloading.set(false);
    }
  }

  private startCooldown(seconds: number): void {
    this.cooldown.set(seconds);
    if (this.timer) {
      clearInterval(this.timer);
    }
    this.timer = setInterval(() => {
      const left = this.cooldown() - 1;
      this.cooldown.set(Math.max(0, left));
      if (left <= 0 && this.timer) {
        clearInterval(this.timer);
        this.timer = null;
      }
    }, 1000);
  }
}

function save(fileName: string, text: string): void {
  const url = URL.createObjectURL(new Blob([text], { type: 'application/json' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = fileName;
  link.click();
  URL.revokeObjectURL(url);
}
