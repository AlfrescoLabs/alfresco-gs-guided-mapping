import { Component, computed, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslatePipe } from '@ngx-translate/core';
import { ApiService } from '../api/api.service';
import { PropertyItem, TargetType } from '../model/api';
import { DataType, PropertyRow } from '../model/mapping';
import { DATA_TYPES, defaultFormat, propertyTitle, targetNameFor } from '../model/sources';
import { MappingStore } from '../state/mapping-store';

/** The property rows of a mapping in edit mode (row 0 is never shown here). */
@Component({
  selector: 'gm-property-rows',
  imports: [
    FormsModule,
    MatAutocompleteModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslatePipe,
  ],
  templateUrl: './property-rows.component.html',
  styleUrl: './property-rows.component.scss',
})
export class PropertyRowsComponent {
  private readonly store = inject(MappingStore);
  private readonly api = inject(ApiService);

  readonly rows = input.required<PropertyRow[]>();
  readonly target = input<TargetType | undefined>(undefined);
  readonly rowsChange = output<PropertyRow[]>();

  readonly dataTypes = DATA_TYPES;
  /** Typed text of each source property field, by row index, while the user types. */
  readonly typed = signal<Record<number, string>>({});
  readonly notFound = signal<Record<number, boolean>>({});
  /** Properties found by lookup outside the schema read. */
  private readonly extra = signal<PropertyItem[]>([]);

  readonly properties = computed(() => [...(this.store.schema()?.properties ?? []), ...this.extra()]);

  title(qname: string): string {
    const item = this.extra().find((property) => property.qname === qname);
    return item ? item.title || qname : propertyTitle(qname, this.store.schema());
  }

  text(index: number, row: PropertyRow): string {
    return this.typed()[index] ?? (row.sourceProperty ? this.title(row.sourceProperty) : '');
  }

  filtered(index: number, row: PropertyRow): PropertyItem[] {
    const query = this.text(index, row).toLowerCase();
    const all = this.properties();
    if (!query || (row.sourceProperty && query === this.title(row.sourceProperty).toLowerCase())) {
      return all;
    }
    return all.filter((item) => item.title.toLowerCase().includes(query) || item.qname.toLowerCase().includes(query));
  }

  onType(index: number, value: string): void {
    this.typed.set({ ...this.typed(), [index]: value });
    this.notFound.set({ ...this.notFound(), [index]: false });
  }

  pick(index: number, qname: string): void {
    const item = this.properties().find((property) => property.qname === qname);
    if (item) {
      this.choose(index, item);
    }
  }

  /** On blur: a typed title or id from the schema is chosen; an unknown id is looked up in the repository. */
  async resolve(index: number): Promise<void> {
    const value = this.typed()[index];
    if (value === undefined) {
      return;
    }
    const text = value.trim();
    const known = this.properties().find(
      (item) => item.qname === text || item.title.toLowerCase() === text.toLowerCase(),
    );
    if (known) {
      this.choose(index, known);
      return;
    }
    const connectionId = this.store.activeConnectionId();
    if (!text || !connectionId || !text.includes(':')) {
      this.notFound.set({ ...this.notFound(), [index]: text !== '' });
      return;
    }
    const result = await this.api.lookup(connectionId, 'property', text).catch(() => null);
    if (result?.found && result.item && 'qname' in result.item) {
      const item = result.item as PropertyItem;
      this.extra.set([...this.extra(), item]);
      this.choose(index, item);
    } else {
      this.notFound.set({ ...this.notFound(), [index]: true });
    }
  }

  setTarget(index: number, value: string): void {
    this.update(index, { targetProperty: value });
  }

  setDataType(index: number, dataType: DataType): void {
    this.update(index, { dataType, format: defaultFormat(dataType) });
  }

  setFormat(index: number, format: string): void {
    this.update(index, { format: format === '' ? undefined : format });
  }

  add(): void {
    this.rowsChange.emit([...this.rows(), { sourceProperty: '', targetProperty: '', dataType: 'string' }]);
  }

  remove(index: number): void {
    const typed = { ...this.typed() };
    delete typed[index];
    this.typed.set(shift(typed, index));
    this.notFound.set(shift({ ...this.notFound() }, index));
    this.rowsChange.emit(this.rows().filter((_, i) => i !== index));
  }

  private choose(index: number, item: PropertyItem): void {
    const typed = { ...this.typed() };
    delete typed[index];
    this.typed.set(typed);
    this.notFound.set({ ...this.notFound(), [index]: false });
    const row = this.rows()[index];
    this.update(index, {
      sourceProperty: item.qname,
      targetProperty: row.targetProperty || targetNameFor(item, this.target()),
      dataType: item.dataType,
      format: defaultFormat(item.dataType),
    });
  }

  private update(index: number, patch: Partial<PropertyRow>): void {
    this.rowsChange.emit(
      this.rows().map((row, i) => {
        if (i !== index) {
          return row;
        }
        const next: PropertyRow = { ...row, ...patch };
        if (next.format === undefined) {
          delete next.format;
        }
        return next;
      }),
    );
  }
}

/** Moves the keys above a removed row down by one. */
function shift<T>(values: Record<number, T>, removed: number): Record<number, T> {
  const result: Record<number, T> = {};
  for (const [key, value] of Object.entries(values)) {
    const index = Number(key);
    if (index < removed) {
      result[index] = value;
    } else if (index > removed) {
      result[index - 1] = value;
    }
  }
  return result;
}
