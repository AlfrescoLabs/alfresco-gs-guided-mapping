import { Component, computed, effect, HostListener, inject, OnDestroy, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatStepper, MatStepperModule } from '@angular/material/stepper';
import { StepperSelectionEvent } from '@angular/cdk/stepper';
import { MatToolbarModule } from '@angular/material/toolbar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { NavigationEnd, Router, RouterOutlet } from '@angular/router';
import { TranslatePipe, TranslateService } from '@ngx-translate/core';
import { filter, map } from 'rxjs';
import { AiHelperComponent } from '../ai/ai-helper.component';
import { CheckRunner } from '../api/check-runner';
import { JsonPanelComponent } from '../json/json-panel.component';
import { LocalPersistence, StorageWarning } from '../state/local-persistence';
import { MappingStore } from '../state/mapping-store';

export const STEPS = ['connect', 'review', 'export'] as const;
export type Step = (typeof STEPS)[number];

const SAVE_DEBOUNCE_MS = 500;

/** Title, the three steps, undo and redo, and the routed step content. */
@Component({
  selector: 'gm-shell',
  imports: [
    AiHelperComponent,
    JsonPanelComponent,
    MatToolbarModule,
    MatButtonModule,
    MatIconModule,
    MatStepperModule,
    MatTooltipModule,
    RouterOutlet,
    TranslatePipe,
  ],
  templateUrl: './shell.component.html',
  styleUrl: './shell.component.scss',
})
export class ShellComponent implements OnDestroy {
  readonly store = inject(MappingStore);
  private readonly router = inject(Router);
  private readonly runner = inject(CheckRunner);
  private readonly persistence = inject(LocalPersistence);
  private readonly snackBar = inject(MatSnackBar);
  private readonly translate = inject(TranslateService);

  readonly steps = STEPS;
  readonly step = toSignal(
    this.router.events.pipe(
      filter((event) => event instanceof NavigationEnd),
      map(() => stepOf(this.router.url)),
    ),
    { initialValue: stepOf(this.router.url) },
  );
  readonly selectedIndex = computed(() => STEPS.indexOf(this.step()));
  private readonly stepper = viewChild(MatStepper);
  readonly hasSchema = computed(() => this.store.schema() !== null);
  readonly hasMappings = computed(() => this.store.entries().length > 0);
  /** Step 2 needs a schema and a ticked group or a mapping (as the review guard). */
  readonly canReview = computed(
    () => this.hasSchema() && (this.store.groups().some((group) => group.ticked) || this.hasMappings()),
  );
  readonly showSide = computed(() => this.step() !== 'connect');
  private saveTimer: ReturnType<typeof setTimeout> | null = null;

  constructor() {
    effect(() => {
      const step = this.step();
      this.runner.setMode(step === 'review' ? 'review' : step === 'export' ? 'export' : null);
    });
    effect(() => {
      this.store.entries();
      this.store.groups();
      this.store.schema();
      this.store.baselineSampleId();
      const identity = this.store.identity();
      if (identity) {
        this.scheduleSave(identity);
      }
    });
    this.persistence.onWarning((warning) => this.warn(warning));
    if (this.persistence.hasOtherVersion()) {
      this.warn('storage.unknownVersion');
    }
  }

  ngOnDestroy(): void {
    if (this.saveTimer) {
      clearTimeout(this.saveTimer);
    }
  }

  completed(step: Step): boolean {
    if (step === 'connect') {
      return this.hasSchema();
    }
    if (step === 'review') {
      return this.hasMappings();
    }
    return false;
  }

  reachable(step: Step): boolean {
    return (
      step === 'connect' ||
      (step === 'review' && this.canReview()) ||
      (step === 'export' && this.hasSchema() && this.hasMappings())
    );
  }

  onSelect(event: StepperSelectionEvent): void {
    const step = STEPS[event.selectedIndex];
    // The guards send an unreachable step to the last reachable one; the stepper then follows the route.
    void this.router.navigate(['/' + step]).then(() => {
      if (stepOf(this.router.url) !== step) {
        const stepper = this.stepper();
        if (stepper) {
          stepper.selectedIndex = this.selectedIndex();
        }
      }
    });
  }

  @HostListener('document:keydown', ['$event'])
  onKey(event: KeyboardEvent): void {
    if (isTextField(event.target)) {
      return;
    }
    const mod = event.ctrlKey || event.metaKey;
    if (!mod || (event.key.toLowerCase() !== 'z' && event.key.toLowerCase() !== 'y')) {
      return;
    }
    const redo = event.key.toLowerCase() === 'y' || event.shiftKey;
    event.preventDefault();
    if (redo) {
      this.store.redo();
    } else {
      this.store.undo();
    }
  }

  private scheduleSave(identity: string): void {
    if (this.saveTimer) {
      clearTimeout(this.saveTimer);
    }
    this.saveTimer = setTimeout(() => {
      this.saveTimer = null;
      this.persistence.save(identity, {
        entries: this.store.entries(),
        schema: this.store.schema(),
        previousSchemaSources: this.store.previousSchemaSources(),
        baselineSampleId: this.store.baselineSampleId(),
        groups: this.store.groups(),
      });
    }, SAVE_DEBOUNCE_MS);
  }

  private warn(warning: StorageWarning): void {
    this.snackBar.open(this.translate.instant(warning, { identity: this.store.identity() ?? '' }), undefined, {
      duration: 8000,
    });
  }
}

export function stepOf(url: string): Step {
  const path = url.split(/[?#]/)[0].replace(/^\//, '');
  return (STEPS as readonly string[]).includes(path) ? (path as Step) : 'connect';
}

function isTextField(target: EventTarget | null): boolean {
  if (!(target instanceof HTMLElement)) {
    return false;
  }
  return target.isContentEditable || ['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName);
}
