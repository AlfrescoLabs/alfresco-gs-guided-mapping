import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslatePipe, TranslateService } from '@ngx-translate/core';
import { MappingStore } from '../state/mapping-store';
import { AiAssistant } from './ai-assistant';
import { Chip, quickChips } from './quick-chips';

/** The AI helper panel of the right column. */
@Component({
  selector: 'gm-ai-helper',
  imports: [
    FormsModule,
    MatButtonModule,
    MatChipsModule,
    MatExpansionModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    TranslatePipe,
  ],
  templateUrl: './ai-helper.component.html',
  styleUrl: './ai-helper.component.scss',
})
export class AiHelperComponent {
  readonly store = inject(MappingStore);
  readonly assistant = inject(AiAssistant);
  private readonly translate = inject(TranslateService);

  readonly message = signal('');
  readonly status = computed(() => this.store.config()?.ai ?? null);
  readonly available = computed(() => this.status()?.available === true);
  readonly chips = computed(() => quickChips(this.store.entries(), this.store.groups()));

  chipText(chip: Chip): string {
    return this.translate.instant(chip.textKey, chip.params);
  }

  useChip(chip: Chip): void {
    if (chip.disabledKey) {
      return;
    }
    if (chip.kind === 'suggest') {
      void this.assistant.suggestMore();
    } else {
      const text = this.chipText(chip);
      void this.assistant.send(chip.textKey === 'ai.chip.explain' ? text + '.' : text);
    }
  }

  send(): void {
    const text = this.message();
    this.message.set('');
    void this.assistant.send(text);
  }
}
