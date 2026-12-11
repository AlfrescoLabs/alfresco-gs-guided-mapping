import { Component, computed, inject, input, OnInit, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslatePipe } from '@ngx-translate/core';
import { ApiService } from '../api/api.service';
import { CategoryItem, LocationItem, MappingCheck, TagItem } from '../model/api';
import { Entry, PropertyRow, Source, userRows } from '../model/mapping';
import {
  buildSource,
  kindOf,
  propertyTitle,
  SOURCE_KINDS,
  SourceKind,
  sourceLabel,
  SourceOption,
  sourceOptions,
  sourceValue,
} from '../model/sources';
import { cleanGroupName, listOrder, validGroupName } from '../model/group-names';
import { MappingStore } from '../state/mapping-store';
import { PropertyRowsComponent } from './property-rows.component';

/** The start values of a draft card ("Add a mapping", or a mapping sent back to draft by a flag action). */
export interface DraftInit {
  index: number;
  source: Source | null;
  targetContentType: string;
  properties: PropertyRow[];
}

/** Flags shown on step 2 cards; the others belong to step 3. */
const REVIEW_FLAGS = new Set(['F4', 'F5', 'F7']);

/** One mapping card of step 2: read mode, edit mode, or a draft that is not in the store yet. */
@Component({
  selector: 'gm-mapping-card',
  imports: [
    FormsModule,
    MatAutocompleteModule,
    MatButtonModule,
    MatCardModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatTooltipModule,
    PropertyRowsComponent,
    TranslatePipe,
  ],
  templateUrl: './mapping-card.component.html',
  styleUrl: './mapping-card.component.scss',
})
export class MappingCardComponent implements OnInit {
  readonly store = inject(MappingStore);
  private readonly api = inject(ApiService);

  /** The store entry; absent for a draft. */
  readonly entry = input<Entry | null>(null);
  readonly draft = input<DraftInit | null>(null);
  readonly index = input(0);
  readonly total = input(1);
  readonly check = input<MappingCheck | null>(null);
  readonly draftDone = output<void>();
  readonly draftDiscard = output<void>();

  readonly kinds = SOURCE_KINDS;
  readonly editing = signal(false);
  readonly kind = signal<SourceKind>('location');
  readonly value = signal('');
  readonly typed = signal<string | null>(null);
  readonly propertyValue = signal('');
  readonly target = signal('');
  /** The text in the target content type field; committed on an option pick or blur. */
  readonly targetText = signal('');
  readonly targetError = signal<string | null>(null);
  readonly rows = signal<PropertyRow[]>([]);
  readonly notFound = signal(false);
  /** Sources found by lookup outside the schema read, as options of their kind. */
  private readonly found = signal<SourceOption[]>([]);

  readonly isDraft = computed(() => this.draft() !== null);
  readonly mode = computed<'read' | 'edit'>(() => (this.isDraft() || this.editing() ? 'edit' : 'read'));
  readonly mapping = computed(() => this.entry()?.mapping ?? null);
  /** The ticked groups that match the typed text. */
  readonly targetOptions = computed(() => {
    const text = this.targetText().trim().toLowerCase();
    const names = listOrder(this.store.groups())
      .filter((group) => group.ticked)
      .map((group) => group.name);
    return text ? names.filter((name) => name.toLowerCase().includes(text)) : names;
  });

  readonly options = computed(() => {
    const kind = this.kind();
    const schema = sourceOptions(kind, this.store.schema());
    const outside = this.found().filter((option) => kindOfValue(option.value, kind));
    return [...schema, ...outside.filter((option) => !schema.some((item) => item.value === option.value))];
  });
  readonly filteredOptions = computed(() => {
    const text = (this.typed() ?? '').toLowerCase();
    const all = this.options();
    return text ? all.filter((option) => option.label.toLowerCase().includes(text)) : all;
  });
  readonly sourceText = computed(() => {
    const typed = this.typed();
    if (typed !== null) {
      return typed;
    }
    return this.options().find((option) => option.value === this.value())?.label ?? '';
  });
  readonly formSource = computed(() => buildSource(this.kind(), this.value(), this.propertyValue()));
  readonly canFinish = computed(
    () => this.formSource() !== null && this.target() !== '' && !this.notFound() && this.typed() === null,
  );

  readonly readSourceLabel = computed(() => {
    const mapping = this.mapping();
    return mapping ? sourceLabel(mapping.source, this.store.schema()) : '';
  });
  readonly chips = computed(() =>
    (this.mapping() ? userRows(this.mapping()!) : []).map((row) => ({
      source: propertyTitle(row.sourceProperty, this.store.schema()),
      target: row.targetProperty,
    })),
  );
  readonly outside = computed(() => {
    const entry = this.entry();
    return !!entry && entry.outsideSchema.includes(sourceValue(entry.mapping.source));
  });
  readonly flags = computed(() => (this.check()?.flags ?? []).filter((flag) => REVIEW_FLAGS.has(flag.code)));

  ngOnInit(): void {
    const draft = this.draft();
    if (draft) {
      this.load(draft.source, draft.targetContentType, userRows(draft as never));
    }
  }

  boxKey(): string {
    const mapping = this.mapping();
    return mapping ? 'review.box.' + kindOf(mapping.source) : '';
  }

  edit(): void {
    const mapping = this.mapping();
    if (!mapping) {
      return;
    }
    this.load(mapping.source, mapping.targetContentType, userRows(mapping));
    this.editing.set(true);
  }

  onKind(kind: SourceKind): void {
    this.kind.set(kind);
    this.value.set('');
    this.typed.set(null);
    this.propertyValue.set('');
    this.notFound.set(false);
  }

  onTyped(text: string): void {
    this.typed.set(text);
    this.notFound.set(false);
  }

  pickSource(value: string): void {
    this.typed.set(null);
    this.value.set(value);
    this.notFound.set(false);
    this.apply();
  }

  /** On blur: a typed label from the options is chosen; an unknown location, tag or category is looked up. */
  async resolveSource(): Promise<void> {
    const text = this.typed();
    if (text === null) {
      return;
    }
    const trimmed = text.trim();
    const known = this.options().find(
      (option) => option.label.toLowerCase() === trimmed.toLowerCase() || option.value === trimmed,
    );
    if (known) {
      this.pickSource(known.value);
      return;
    }
    if (!trimmed) {
      this.typed.set(null);
      this.value.set('');
      return;
    }
    const option = await this.lookup(this.kind(), trimmed);
    if (option) {
      this.found.set([...this.found(), option]);
      const entry = this.entry();
      if (entry) {
        this.store.setOutsideSchema(entry.localKey, [...entry.outsideSchema, option.value]);
      }
      this.pickSource(option.value);
    } else {
      this.notFound.set(true);
    }
  }

  onPropertyValue(text: string): void {
    this.propertyValue.set(text);
    this.apply();
  }

  onTargetText(text: string): void {
    this.targetText.set(text);
    this.targetError.set(null);
  }

  /** On an option pick or blur: a valid name becomes the target; the name rules apply in the store. */
  commitTarget(text: string = this.targetText()): void {
    const name = cleanGroupName(text);
    this.targetText.set(name);
    if (name === '') {
      this.targetError.set(null);
      this.target.set('');
      return;
    }
    if (!validGroupName(name)) {
      this.targetError.set('groups.nameInvalid');
      return;
    }
    this.targetError.set(null);
    this.target.set(name);
    this.apply();
  }

  onRows(rows: PropertyRow[]): void {
    this.rows.set(rows);
    this.apply();
  }

  done(): void {
    if (!this.canFinish()) {
      return;
    }
    const draft = this.draft();
    if (draft) {
      this.store.addMapping(
        { targetContentType: this.target(), source: this.formSource()!, properties: completeRows(this.rows()) },
        draft.index,
      );
      this.draftDone.emit();
      return;
    }
    this.apply();
    this.editing.set(false);
  }

  accept(): void {
    const entry = this.entry();
    if (entry) {
      this.store.accept(entry.localKey);
    }
  }

  remove(): void {
    if (this.isDraft()) {
      this.draftDiscard.emit();
      return;
    }
    const entry = this.entry();
    if (entry) {
      this.store.deleteMapping(entry.localKey);
    }
  }

  moveUp(): void {
    const entry = this.entry();
    if (entry && this.index() > 0) {
      this.store.move(entry.localKey, this.index() - 1);
    }
  }

  moveDown(): void {
    const entry = this.entry();
    if (entry && this.index() < this.total() - 1) {
      this.store.move(entry.localKey, this.index() + 1);
    }
  }

  /** Edit mode applies every complete change at once, so the JSON panel and the undo history follow. */
  private apply(): void {
    const entry = this.entry();
    const source = this.formSource();
    if (!entry || this.isDraft() || !source || !this.target() || this.notFound()) {
      return;
    }
    this.store.updateMapping(
      entry.localKey,
      { source, targetContentType: this.target(), properties: completeRows(this.rows()) },
      'user',
    );
  }

  private load(source: Source | null, target: string, rows: PropertyRow[]): void {
    this.kind.set(source ? kindOf(source) : 'location');
    this.value.set(source ? sourceValue(source) : '');
    this.propertyValue.set(source?.type === 'property' ? source.value : '');
    this.typed.set(null);
    this.target.set(target);
    this.targetText.set(target);
    this.targetError.set(null);
    this.rows.set(rows);
    this.notFound.set(false);
    const entry = this.entry();
    if (entry && source && entry.outsideSchema.includes(sourceValue(source))) {
      this.found.set([
        ...this.found(),
        { value: sourceValue(source), label: sourceLabel(source, this.store.schema()) },
      ]);
    }
  }

  private async lookup(kind: SourceKind, text: string): Promise<SourceOption | null> {
    const connectionId = this.store.activeConnectionId();
    if (!connectionId || kind === 'type' || kind === 'property') {
      return null;
    }
    if (kind === 'location') {
      const result = await this.api.lookup(connectionId, 'location', text).catch(() => null);
      const item = result?.found ? (result.item as LocationItem) : null;
      return item ? { value: item.path, label: item.display } : null;
    }
    const tag = await this.api.lookup(connectionId, 'tag', text).catch(() => null);
    if (tag?.found && tag.item) {
      const item = tag.item as TagItem;
      return { value: 'tag:' + item.name, label: item.name };
    }
    const category = await this.api.lookup(connectionId, 'category', text).catch(() => null);
    if (category?.found && category.item) {
      const item = category.item as CategoryItem;
      return { value: 'category:' + item.path, label: item.path };
    }
    return null;
  }
}

/** Rows without a source property or a target name are kept in the form only. */
function completeRows(rows: PropertyRow[]): PropertyRow[] {
  return rows.filter((row) => row.sourceProperty !== '' && row.targetProperty.trim() !== '');
}

function kindOfValue(value: string, kind: SourceKind): boolean {
  if (kind === 'label') {
    return value.startsWith('tag:') || value.startsWith('category:');
  }
  return kind === 'location' && value.startsWith('/');
}
