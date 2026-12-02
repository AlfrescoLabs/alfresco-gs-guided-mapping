import { computed, Injectable, signal } from '@angular/core';
import {
  CheckResponse,
  ConfigResponse,
  ConnectionResponse,
  Flag,
  Operation,
  RepositorySchema,
  TargetType,
} from '../model/api';
import { clone } from '../model/clone';
import { contentTypeRow } from '../model/content-type-row';
import {
  AcceptedFlag,
  Entry,
  Mapping,
  MappingFile,
  PropertyRow,
  Source,
  sourceKey,
  userRows,
  WorkingMapping,
  WorkingState,
} from '../model/mapping';
import { UndoHistory } from './undo-history';

/** Where a change comes from: the user (cards, JSON panel) or the AI helper. */
export type ChangeBy = 'user' | 'ai';

let keyCounter = 0;
function newLocalKey(): string {
  keyCounter += 1;
  return `k-${Date.now().toString(36)}-${keyCounter}`;
}

/** The browser state of the tool, for the active connection identity. */
@Injectable({ providedIn: 'root' })
export class MappingStore {
  readonly config = signal<ConfigResponse | null>(null);
  readonly connections = signal<ConnectionResponse[]>([]);
  readonly activeConnectionId = signal<string | null>(null);
  readonly identity = signal<string | null>(null);
  readonly schema = signal<RepositorySchema | null>(null);
  readonly previousSchemaSources = signal<Source[]>([]);
  readonly entries = signal<Entry[]>([]);
  readonly revision = signal(0);
  readonly baselineSampleId = signal<string | null>(null);
  readonly checkResult = signal<CheckResponse | null>(null);
  /** True once step 2 asked for rule suggestions for the current identity and schema. */
  readonly suggestionsRequested = signal(false);

  private history = new UndoHistory();
  readonly canUndo = signal(false);
  readonly canRedo = signal(false);

  readonly activeConnection = computed(
    () => this.connections().find((connection) => connection.id === this.activeConnectionId()) ?? null,
  );

  /** The export shape shown in the JSON panel. */
  readonly mappingFile = computed<MappingFile>(() => ({
    formatVersion: 1,
    mappings: this.entries().map((entry) => exportMapping(entry.mapping)),
  }));

  /** The state sent to the server (browser-only fields stripped). */
  workingState(): WorkingState {
    return { formatVersion: 1, mappings: this.entries().map((entry) => clone(entry.mapping)) };
  }

  /** Sources of earlier schema reads, sent with every check (for flag F4). */
  earlierSources(): Source[] {
    return this.previousSchemaSources();
  }

  // Connection and schema

  setSchema(schema: RepositorySchema): void {
    const previous = this.schema();
    if (previous) {
      const known = new Set(this.previousSchemaSources().map(sourceKey));
      const added = schemaSources(previous).filter((source) => !known.has(sourceKey(source)));
      this.previousSchemaSources.set([...this.previousSchemaSources(), ...added]);
    }
    this.schema.set(schema);
    this.suggestionsRequested.set(false);
  }

  /** Switches to another identity: clears the undo history and loads the given saved state. */
  loadIdentity(
    identity: string | null,
    entries: Entry[],
    schema: RepositorySchema | null,
    previous: Source[],
    baseline: string | null,
  ): void {
    this.identity.set(identity);
    this.entries.set(entries);
    this.schema.set(schema);
    this.previousSchemaSources.set(previous);
    this.baselineSampleId.set(baseline);
    this.checkResult.set(null);
    this.suggestionsRequested.set(false);
    this.history.clear();
    this.refreshHistory();
    this.bump();
  }

  // Mapping changes

  /** Applies server suggestions: temporary ids {@code new-<n>} become {@code m-<n>}. */
  applySuggestions(mappings: WorkingMapping[]): void {
    this.change(() => {
      const added = mappings.map((mapping) => this.newEntry({ ...mapping, id: this.nextId(), rev: 0 }));
      this.entries.set([...this.entries(), ...added]);
    });
  }

  /** Adds a finished draft as an accepted mapping made by the user. */
  addMapping(draft: Omit<Mapping, 'id' | 'acceptedFlags'>, index?: number): void {
    this.change(() => {
      const mapping: WorkingMapping = {
        ...draft,
        id: this.nextId(),
        properties: this.withRowZero(draft.targetContentType, userRows(draft as Mapping)),
        acceptedFlags: [],
        status: 'accepted',
        reasonKey: 'reason.manual',
        reasonParams: {},
        editedBy: 'user',
        rev: 0,
      };
      const list = [...this.entries()];
      list.splice(index ?? list.length, 0, this.newEntry(mapping));
      this.entries.set(list);
    });
  }

  /** Changes a mapping. A user change of source or target sets "Edited by you"; an AI change makes it a suggestion again. */
  updateMapping(
    localKey: string,
    patch: Partial<Pick<Mapping, 'source' | 'targetContentType' | 'properties'>>,
    by: ChangeBy,
  ): void {
    const current = this.entries().find((entry) => entry.localKey === localKey)?.mapping;
    if (current && by === 'user' && unchanged(current, patch)) {
      return;
    }
    this.change(() =>
      this.edit(localKey, (mapping) => {
        const next: WorkingMapping = { ...mapping, ...patch };
        const sourceOrTarget =
          (patch.source && JSON.stringify(patch.source) !== JSON.stringify(mapping.source)) ||
          (patch.targetContentType && patch.targetContentType !== mapping.targetContentType);
        next.properties = this.withRowZero(next.targetContentType, userRows(next));
        if (by === 'ai') {
          next.status = 'suggested';
          next.editedBy = 'ai';
          next.reasonKey = 'reason.ai';
        } else if (sourceOrTarget) {
          next.reasonKey = 'reason.edited';
          next.reasonParams = {};
          next.editedBy = 'user';
        }
        return next;
      }),
    );
  }

  deleteMapping(localKey: string): void {
    this.change(() => this.entries.set(this.entries().filter((entry) => entry.localKey !== localKey)));
  }

  move(localKey: string, toIndex: number): void {
    this.change(() => {
      const list = [...this.entries()];
      const from = list.findIndex((entry) => entry.localKey === localKey);
      if (from < 0) {
        return;
      }
      const [entry] = list.splice(from, 1);
      list.splice(Math.max(0, Math.min(toIndex, list.length)), 0, entry);
      this.entries.set(list);
    });
  }

  accept(localKey: string): void {
    this.change(() =>
      this.edit(localKey, (mapping) => ({
        ...mapping,
        status: 'accepted',
        editedBy: mapping.editedBy === 'ai' ? null : mapping.editedBy,
      })),
    );
  }

  acceptAll(): void {
    this.change(() => {
      this.entries.set(
        this.entries().map((entry) =>
          entry.mapping.status === 'suggested' ? this.bumpEntry(entry, { status: 'accepted' }) : entry,
        ),
      );
    });
  }

  /** Accepts an acceptable flag: stores its code and subject. F0 is handled by {@link accept}. */
  acceptFlag(localKey: string, flag: Flag): void {
    if (!flag.acceptable || !flag.subject) {
      return;
    }
    const accepted: AcceptedFlag = {
      code: flag.code as AcceptedFlag['code'],
      subject: flag.subject,
      acceptedAt: new Date().toISOString(),
    };
    this.change(() =>
      this.edit(localKey, (mapping) => ({ ...mapping, acceptedFlags: [...mapping.acceptedFlags, accepted] })),
    );
  }

  /** Removes every row with this source property, except row 0. */
  removePropertyRows(localKey: string, propertyId: string): void {
    this.change(() =>
      this.edit(localKey, (mapping) => ({
        ...mapping,
        properties: mapping.properties.filter((row) => row.generated || row.sourceProperty !== propertyId),
      })),
    );
  }

  /** Removes the later of two rows that write the same target property. */
  removeLaterDuplicateRow(localKey: string, targetProperty: string): void {
    this.change(() =>
      this.edit(localKey, (mapping) => {
        const indexes = mapping.properties
          .map((row, i) => (!row.generated && row.targetProperty === targetProperty ? i : -1))
          .filter((i) => i >= 0);
        if (indexes.length < 2) {
          return mapping;
        }
        const drop = indexes[indexes.length - 1];
        return { ...mapping, properties: mapping.properties.filter((_, i) => i !== drop) };
      }),
    );
  }

  /** Gives a mapping a new id (for duplicate ids); its accepted flags are dropped. */
  newId(localKey: string): void {
    this.change(() => this.edit(localKey, (mapping) => ({ ...mapping, id: this.nextId(), acceptedFlags: [] })));
  }

  /** Removes a mapping and returns it, so the review step can open it as a draft at its old position. */
  toDraft(localKey: string): { index: number; mapping: WorkingMapping } | null {
    const index = this.entries().findIndex((entry) => entry.localKey === localKey);
    if (index < 0) {
      return null;
    }
    const mapping = clone(this.entries()[index].mapping);
    this.change(() => this.entries.set(this.entries().filter((entry) => entry.localKey !== localKey)));
    return { index, mapping: { ...mapping, acceptedFlags: [] } };
  }

  /** Drops accepted flags that a new sample reset. Not an undo step; removed from the history too. */
  dropAcceptedFlags(resets: { index: number; code: string; subject: unknown }[]): void {
    const byIndex = new Map<string, { code: string; subject: string }[]>();
    const list = this.entries();
    for (const reset of resets) {
      const entry = list[reset.index];
      if (entry) {
        const items = byIndex.get(entry.localKey) ?? [];
        items.push({ code: reset.code, subject: JSON.stringify(reset.subject) });
        byIndex.set(entry.localKey, items);
      }
    }
    const matches = (localKey: string, flag: AcceptedFlag) =>
      (byIndex.get(localKey) ?? []).some(
        (item) => item.code === flag.code && item.subject === JSON.stringify(flag.subject),
      );
    this.entries.set(
      list.map((entry) =>
        byIndex.has(entry.localKey)
          ? {
              ...entry,
              mapping: {
                ...entry.mapping,
                acceptedFlags: entry.mapping.acceptedFlags.filter((flag) => !matches(entry.localKey, flag)),
              },
            }
          : entry,
      ),
    );
    this.history.dropAcceptedFlags(matches);
    this.bump();
  }

  setBaseline(sampleId: string | null): void {
    this.baselineSampleId.set(sampleId);
  }

  setOutsideSchema(localKey: string, values: string[]): void {
    this.entries.set(
      this.entries().map((entry) => (entry.localKey === localKey ? { ...entry, outsideSchema: values } : entry)),
    );
  }

  /**
   * Applies a valid JSON panel text. Entries match by position when the count is unchanged, else by
   * id; matched entries keep status and reason, a changed source or target sets "Edited by you",
   * and a changed id drops accepted flags.
   */
  setFromJson(file: MappingFile): void {
    this.change(() => {
      const old = this.entries();
      const sameCount = old.length === file.mappings.length;
      const used = new Set<number>();
      const next = file.mappings.map((mapping, i) => {
        let match = -1;
        if (sameCount) {
          match = i;
        } else {
          match = old.findIndex((entry, j) => !used.has(j) && entry.mapping.id === mapping.id);
        }
        const properties = this.withRowZero(mapping.targetContentType, userRows(mapping));
        if (match < 0) {
          return this.newEntry({
            ...mapping,
            properties,
            status: 'accepted',
            reasonKey: 'reason.manual',
            reasonParams: {},
            editedBy: 'user',
            rev: 0,
          });
        }
        used.add(match);
        const previous = old[match];
        const changedSourceOrTarget =
          JSON.stringify(previous.mapping.source) !== JSON.stringify(mapping.source) ||
          previous.mapping.targetContentType !== mapping.targetContentType;
        const working: WorkingMapping = {
          ...previous.mapping,
          ...mapping,
          properties,
          acceptedFlags: previous.mapping.id === mapping.id ? mapping.acceptedFlags : [],
          rev: previous.mapping.rev + 1,
        };
        if (changedSourceOrTarget) {
          working.reasonKey = 'reason.edited';
          working.reasonParams = {};
          working.editedBy = 'user';
        }
        return { ...previous, mapping: working };
      });
      this.entries.set(next);
    }, 'json');
  }

  // AI operations

  /** The revision of every entry, keyed by local key; sent with an AI request and used to drop stale operations. */
  mappingRevs(): Record<string, number> {
    return Object.fromEntries(this.entries().map((entry) => [entry.localKey, entry.mapping.rev]));
  }

  /**
   * Applies AI operations in list order as one undo step. An operation on a mapping that
   * changed after the request (other rev, or created since) is dropped, and so is one on an id that no
   * longer exists. Added and updated mappings become "Suggested" with the AI marker; a move keeps the status.
   */
  applyAiOperations(operations: Operation[], requestRevs: Record<string, number>): AiApplyResult {
    const result: AiApplyResult = { applied: 0, dropped: [], deleted: [] };
    if (operations.length === 0) {
      return result;
    }
    this.change(() => {
      let list = [...this.entries()];
      const find = (id: string) => list.findIndex((entry) => entry.mapping.id === id);
      const fresh = (entry: Entry) => requestRevs[entry.localKey] === entry.mapping.rev;
      for (const operation of operations) {
        if (operation.op === 'add') {
          const mapping: WorkingMapping = {
            id: this.nextIdIn(list),
            targetContentType: operation.mapping.targetContentType,
            source: operation.mapping.source,
            properties: this.withRowZero(operation.mapping.targetContentType, operation.mapping.properties),
            acceptedFlags: [],
            status: 'suggested',
            reasonKey: 'reason.ai',
            reasonParams: {},
            editedBy: 'ai',
            rev: 0,
          };
          list.push(this.newEntry(mapping));
          result.applied++;
          continue;
        }
        const index = find(operation.id);
        if (index < 0 || !fresh(list[index])) {
          result.dropped.push(operation);
          continue;
        }
        const entry = list[index];
        if (operation.op === 'delete') {
          result.deleted.push({ mapping: clone(entry.mapping), index });
          list = list.filter((_, i) => i !== index);
        } else if (operation.op === 'move') {
          const [moved] = list.splice(index, 1);
          list.splice(Math.max(0, Math.min(operation.toIndex, list.length)), 0, moved);
        } else {
          const before = entry.mapping;
          const next: WorkingMapping = {
            ...before,
            targetContentType: operation.mapping.targetContentType,
            source: operation.mapping.source,
            properties: this.withRowZero(operation.mapping.targetContentType, operation.mapping.properties),
            status: 'suggested',
            reasonKey: 'reason.ai',
            reasonParams: {},
            editedBy: 'ai',
          };
          next.acceptedFlags = keptFlags(before, next, list);
          list[index] = { ...entry, mapping: { ...next, rev: before.rev + 1 } };
        }
        result.applied++;
      }
      this.entries.set(list);
    });
    return result;
  }

  /** "Restore" after an AI deletion: adds the mapping back at its old position, as a new change. */
  restoreDeleted(mapping: WorkingMapping, index: number): void {
    this.change(() => {
      const list = [...this.entries()];
      const id = list.some((entry) => entry.mapping.id === mapping.id) ? this.nextIdIn(list) : mapping.id;
      list.splice(Math.min(index, list.length), 0, this.newEntry({ ...clone(mapping), id, rev: mapping.rev + 1 }));
      this.entries.set(list);
    });
  }

  // Undo

  undo(): void {
    const previous = this.history.undo(this.entries());
    if (previous) {
      this.restore(previous);
    }
  }

  redo(): void {
    const next = this.history.redo(this.entries());
    if (next) {
      this.restore(next);
    }
  }

  // Helpers

  /** Row 0 for a target, from the configured targets and the schema types. */
  withRowZero(target: string, rows: PropertyRow[]): PropertyRow[] {
    const config = this.targetType(target);
    if (!config) {
      return rows;
    }
    const types = (this.schema()?.types ?? []).map((type) => type.qname);
    return [contentTypeRow(config, types), ...rows];
  }

  targetType(name: string): TargetType | undefined {
    return this.config()?.targets.find((target) => target.name === name);
  }

  private restore(entries: Entry[]): void {
    const current = new Map(this.entries().map((entry) => [entry.localKey, entry.mapping.rev]));
    this.entries.set(
      entries.map((entry) => ({
        ...entry,
        mapping: { ...entry.mapping, rev: Math.max(entry.mapping.rev, current.get(entry.localKey) ?? 0) + 1 },
      })),
    );
    this.refreshHistory();
    this.bump();
  }

  private change(apply: () => void, group?: string): void {
    this.history.push(this.entries(), group);
    apply();
    this.refreshHistory();
    this.bump();
  }

  private edit(localKey: string, update: (mapping: WorkingMapping) => WorkingMapping): void {
    this.entries.set(
      this.entries().map((entry) => {
        if (entry.localKey !== localKey) {
          return entry;
        }
        const mapping = update(entry.mapping);
        return mapping === entry.mapping ? entry : { ...entry, mapping: { ...mapping, rev: entry.mapping.rev + 1 } };
      }),
    );
  }

  private bumpEntry(entry: Entry, patch: Partial<WorkingMapping>): Entry {
    return { ...entry, mapping: { ...entry.mapping, ...patch, rev: entry.mapping.rev + 1 } };
  }

  private newEntry(mapping: WorkingMapping): Entry {
    return { localKey: newLocalKey(), mapping, outsideSchema: [] };
  }

  /** {@code m-<n>} with n = highest number in use + 1. */
  /** {@code m-<n>} with n = highest number in the given list + 1. */
  private nextIdIn(list: Entry[]): string {
    const numbers = list
      .map((entry) => /^m-(\d+)$/.exec(entry.mapping.id))
      .filter((match): match is RegExpExecArray => match !== null)
      .map((match) => Number(match[1]));
    return `m-${Math.max(0, ...numbers) + 1}`;
  }

  private nextId(): string {
    const numbers = this.entries()
      .map((entry) => /^m-(\d+)$/.exec(entry.mapping.id))
      .filter((match): match is RegExpExecArray => match !== null)
      .map((match) => Number(match[1]));
    const pending = this.pendingIds;
    const next = Math.max(0, ...numbers, ...pending) + 1;
    this.pendingIds.push(next);
    queueMicrotask(() => (this.pendingIds = []));
    return `m-${next}`;
  }

  private pendingIds: number[] = [];

  private bump(): void {
    this.revision.set(this.revision() + 1);
  }

  private refreshHistory(): void {
    this.canUndo.set(this.history.canUndo());
    this.canRedo.set(this.history.canRedo());
  }
}

/** True when a user patch leaves source, target and rows 1 and later as they are (row 0 is derived). */
function unchanged(
  mapping: WorkingMapping,
  patch: Partial<Pick<Mapping, 'source' | 'targetContentType' | 'properties'>>,
): boolean {
  const target = patch.targetContentType ?? mapping.targetContentType;
  const source = patch.source ?? mapping.source;
  const rows = userRows({ ...mapping, properties: patch.properties ?? mapping.properties });
  return (
    target === mapping.targetContentType &&
    JSON.stringify(source) === JSON.stringify(mapping.source) &&
    JSON.stringify(rows) === JSON.stringify(userRows(mapping))
  );
}

/** What {@link MappingStore.applyAiOperations} did, for the chat. */
export interface AiApplyResult {
  applied: number;
  dropped: Operation[];
  deleted: { mapping: WorkingMapping; index: number }[];
}

/**
 * Accepted flags that still apply after an AI update: F1 when the source is unchanged, F2 and F3 when the
 * property is still mapped, F6 when the own source and the other mapping with its source are unchanged.
 */
function keptFlags(before: WorkingMapping, after: WorkingMapping, list: Entry[]): AcceptedFlag[] {
  const sameSource = JSON.stringify(before.source) === JSON.stringify(after.source);
  const mapped = new Set(after.properties.filter((row) => !row.generated).map((row) => row.sourceProperty));
  return before.acceptedFlags.filter((flag) => {
    const subject = flag.subject as Record<string, unknown>;
    switch (flag.code) {
      case 'F1':
        return sameSource;
      case 'F2':
      case 'F3':
        return typeof subject['property'] === 'string' && mapped.has(subject['property']);
      case 'F6': {
        const other = list.find((entry) => entry.mapping.id === subject['otherMapping']);
        return sameSource && !!other && JSON.stringify(other.mapping.source) === JSON.stringify(subject['otherSource']);
      }
      default:
        return false;
    }
  });
}

function exportMapping(mapping: WorkingMapping): Mapping {
  return {
    id: mapping.id,
    targetContentType: mapping.targetContentType,
    source: mapping.source,
    properties: mapping.properties,
    acceptedFlags: mapping.acceptedFlags,
  };
}

function schemaSources(schema: RepositorySchema): Source[] {
  return [
    ...schema.locations.map(
      (item) => ({ signal: 'location', type: 'folder', path: item.path, includeSubfolders: true }) as Source,
    ),
    ...schema.types.map((item) => ({ signal: 'type', type: 'contentType', contentType: item.qname }) as Source),
    ...schema.tags.map((item) => ({ signal: 'label', type: 'tag', tag: item.name }) as Source),
    ...schema.categories.map((item) => ({ signal: 'label', type: 'category', path: item.path }) as Source),
  ];
}
