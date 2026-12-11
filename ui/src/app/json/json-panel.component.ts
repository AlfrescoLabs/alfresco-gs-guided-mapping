import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { TranslatePipe } from '@ngx-translate/core';
import { MappingFile, PropertyRow } from '../model/mapping';
import { MappingStore } from '../state/mapping-store';
import { checkJson, JsonProblem } from './json-check';

/** The JSON file in the right column: editable, checked as the user types, valid text applies to the store. */
@Component({
  selector: 'gm-json-panel',
  imports: [MatButtonModule, MatCardModule, TranslatePipe],
  templateUrl: './json-panel.component.html',
  styleUrl: './json-panel.component.scss',
})
export class JsonPanelComponent {
  private readonly store = inject(MappingStore);

  readonly text = signal('');
  readonly problem = signal<JsonProblem | null>(null);
  readonly rowZeroReverted = signal(false);
  readonly copied = signal(false);
  private focused = false;

  readonly summary = computed(() => {
    const file = this.store.mappingFile();
    return {
      mappings: file.mappings.length,
      properties: file.mappings.reduce((sum, mapping) => sum + mapping.properties.length, 0),
    };
  });

  constructor() {
    // Re-render after changes from the cards, the AI or undo; never while the user types in the panel.
    effect(() => {
      const file = this.store.mappingFile();
      if (!untracked(() => this.focused)) {
        this.text.set(render(file));
        untracked(() => this.problem.set(null));
      }
    });
  }

  onFocus(): void {
    this.focused = true;
  }

  /** Leaving the panel with valid JSON commits the names: groups are matched or created now. */
  onBlur(): void {
    this.focused = false;
    if (!this.problem()) {
      this.store.commitNames();
      this.text.set(render(this.store.mappingFile()));
      this.rowZeroReverted.set(false);
    }
  }

  onInput(text: string): void {
    this.text.set(text);
    const result = checkJson(text);
    if (!result.ok) {
      this.problem.set(result.problem);
      return;
    }
    this.problem.set(null);
    this.rowZeroReverted.set(this.rowZeroChanged(result.value));
    if (render(result.value) !== render(this.store.mappingFile())) {
      this.store.setFromJson(result.value);
    }
  }

  async copy(): Promise<void> {
    await navigator.clipboard?.writeText(this.text());
    this.copied.set(true);
    setTimeout(() => this.copied.set(false), 1500);
  }

  /** Row 0 is generated from the content type; an edit of it is not kept. */
  private rowZeroChanged(file: MappingFile): boolean {
    return file.mappings.some((mapping) => {
      const typed = mapping.properties[0];
      const expected = this.store.withRowZero(mapping, [])[0];
      return !!expected && !!typed && rowText(typed) !== rowText(expected);
    });
  }
}

function render(file: MappingFile): string {
  return JSON.stringify(file, null, 2);
}

function rowText(row: PropertyRow): string {
  return JSON.stringify([
    row.sourceProperty,
    row.targetProperty,
    row.dataType,
    row.format ?? null,
    row.generated ?? false,
  ]);
}
