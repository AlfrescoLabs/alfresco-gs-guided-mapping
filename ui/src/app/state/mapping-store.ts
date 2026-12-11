import { computed, Injectable, signal } from '@angular/core';
import { CheckResponse, ConfigResponse, ConnectionResponse, Flag, Operation, RepositorySchema } from '../model/api';
import { clone } from '../model/clone';
import { contentTypeRow } from '../model/content-type-row';
import {
  cleanGroupName,
  findGroup,
  groupKey,
  mergeAiGroups,
  mergeRuleGroups,
  sameGroup,
  validGroupName,
} from '../model/group-names';
import {
  AcceptedFlag,
  Entry,
  Group,
  Mapping,
  MappingFile,
  PropertyRow,
  Source,
  sourceKey,
  userRows,
  WorkingMapping,
  WorkingState,
} from '../model/mapping';
import { Snapshot, UndoHistory } from './undo-history';

/** Where a change comes from: the user (cards, JSON panel) or the AI helper. */
export type ChangeBy = 'user' | 'ai';

/** How AI operations are applied: suggest keeps only adds for the groups of its set; chat may change anything. */
export type AiMode = { kind: 'suggest'; set: string[] } | { kind: 'chat' };

/** The result of a group action of the user. */
export type GroupResult = 'ok' | 'invalid' | 'taken' | 'blocked';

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
  readonly groups = signal<Group[]>([]);
  readonly revision = signal(0);
  readonly baselineSampleId = signal<string | null>(null);
  readonly checkResult = signal<CheckResponse | null>(null);

  private history = new UndoHistory();
  private stepCounter = 0;
  private readonly undone = new Set<number>();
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
    return {
      formatVersion: 1,
      mappings: this.entries().map((entry) => clone(entry.mapping)),
      groups: clone(this.groups()),
    };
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
  }

  /** Switches to another identity: clears the undo history and loads the given saved state. */
  loadIdentity(
    identity: string | null,
    entries: Entry[],
    schema: RepositorySchema | null,
    previous: Source[],
    baseline: string | null,
    groups: Group[] = [],
  ): void {
    this.identity.set(identity);
    this.entries.set(entries);
    this.groups.set(groups);
    this.schema.set(schema);
    this.previousSchemaSources.set(previous);
    this.baselineSampleId.set(baseline);
    this.checkResult.set(null);
    this.history.clear();
    this.undone.clear();
    this.refreshHistory();
    this.bump();
  }

  // Groups proposed by the rules and the AI: not undo steps, applied to every snapshot too.

  /** The rule groups of a schema read: unticked rule and AI groups are replaced. */
  setRuleGroups(rules: Group[]): void {
    this.patchGroups((groups) => mergeRuleGroups(groups, rules));
  }

  /** New AI groups; a group with an existing name only adds its sources. */
  addAiGroups(groups: Group[]): void {
    this.patchGroups((current) => mergeAiGroups(current, groups));
  }

  // Group actions of the user: undo steps.

  tick(name: string): void {
    this.change(() => this.setGroup(name, (group) => ({ ...group, ticked: true })));
  }

  /** A group with mappings cannot be unticked. Unticking clears the "done" mark. */
  untick(name: string): GroupResult {
    if (this.mappingsOf(name).length > 0) {
      return 'blocked';
    }
    this.change(() => this.setGroup(name, (group) => ({ ...group, ticked: false, suggestionsDone: false })));
    return 'ok';
  }

  /** A typed name: an existing group (shown or not) is ticked; else a new ticked user group is added. */
  typeGroup(text: string): GroupResult {
    const name = cleanGroupName(text);
    if (!validGroupName(name)) {
      return 'invalid';
    }
    const existing = findGroup(this.groups(), name);
    if (existing) {
      if (!existing.ticked) {
        this.tick(existing.name);
      }
      return 'ok';
    }
    this.change(() =>
      this.groups.set([...this.groups(), { name, origin: 'user', ticked: true, sources: [], suggestionsDone: false }]),
    );
    return 'ok';
  }

  /** Renames a group and the target content type of its mappings; their status stays. */
  rename(oldName: string, text: string): GroupResult {
    const name = cleanGroupName(text);
    if (!validGroupName(name)) {
      return 'invalid';
    }
    const other = findGroup(this.groups(), name);
    if (other && !sameGroup(other.name, oldName)) {
      return 'taken';
    }
    const key = groupKey(oldName);
    this.change(() => {
      this.groups.set(
        this.groups().map((group) => (groupKey(group.name) === key ? { ...group, name, origin: 'user' } : group)),
      );
      this.entries.set(
        this.entries().map((entry) =>
          groupKey(entry.mapping.targetContentType) === key
            ? this.bumpEntry(entry, this.withTarget(entry.mapping, name))
            : entry,
        ),
      );
    });
    return 'ok';
  }

  /** Only an unticked user group without mappings can be deleted. */
  deleteGroup(name: string): GroupResult {
    const group = findGroup(this.groups(), name);
    if (!group || group.ticked || group.origin !== 'user' || this.mappingsOf(name).length > 0) {
      return 'blocked';
    }
    this.change(() => this.groups.set(this.groups().filter((item) => item !== group)));
    return 'ok';
  }

  /** Sets or clears the repository type; the mappings of the group get a new row 0 and keep their status. */
  setRepositoryType(name: string, repositoryType: string | undefined): void {
    const key = groupKey(name);
    this.change(() => {
      this.setGroup(name, (group) => {
        const next = { ...group };
        if (repositoryType) {
          next.repositoryType = repositoryType;
        } else {
          delete next.repositoryType;
        }
        return next;
      });
      this.entries.set(
        this.entries().map((entry) =>
          groupKey(entry.mapping.targetContentType) === key
            ? this.bumpEntry(entry, { properties: this.withRowZero(entry.mapping, userRows(entry.mapping)) })
            : entry,
        ),
      );
    });
  }

  /** The mappings whose target content type is the group. */
  mappingsOf(name: string): Entry[] {
    const key = groupKey(name);
    return this.entries().filter((entry) => groupKey(entry.mapping.targetContentType) === key);
  }

  /** Applies the name rules to every mapping (the JSON panel lost focus with valid JSON). */
  commitNames(): void {
    const before = JSON.stringify(this.workingState());
    const next = applyNameRules(this.entries(), this.groups());
    if (
      JSON.stringify({ formatVersion: 1, mappings: next.entries.map((e) => e.mapping), groups: next.groups }) === before
    ) {
      return;
    }
    this.change(() => {
      this.groups.set(next.groups);
      this.entries.set(next.entries.map((entry) => this.refreshRowZero(entry)));
    }, 'json');
  }

  // Mapping changes

  /**
   * Applies the rule suggestions of one run and marks the groups of the set as done, in one undo step.
   * Temporary ids {@code new-<n>} become {@code m-<n>}; the token identifies the step.
   */
  applySuggestions(mappings: WorkingMapping[], set: string[] = []): { token: number; ids: string[] } {
    const ids: string[] = [];
    const token = this.change(() => {
      const list = [...this.entries()];
      for (const mapping of mappings) {
        const id = this.nextIdIn(list);
        ids.push(id);
        list.push(this.newEntry({ ...mapping, id, rev: 0 }));
      }
      this.entries.set(list);
      const keys = new Set(set.map(groupKey));
      this.groups.set(
        this.groups().map((group) => (keys.has(groupKey(group.name)) ? { ...group, suggestionsDone: true } : group)),
      );
    });
    return { token, ids };
  }

  /** Adds a finished draft as an accepted mapping made by the user; the name rules apply. */
  addMapping(draft: Omit<Mapping, 'id' | 'acceptedFlags'>, index?: number): void {
    this.change(() => {
      const mapping: WorkingMapping = {
        ...draft,
        id: this.nextId(),
        properties: userRows(draft as Mapping),
        acceptedFlags: [],
        status: 'accepted',
        reasonKey: 'reason.manual',
        reasonParams: {},
        editedBy: 'user',
        rev: 0,
      };
      const list = [...this.entries()];
      list.splice(index ?? list.length, 0, this.newEntry(mapping));
      this.commitList(list);
    });
  }

  /**
   * Changes a mapping. A user change of source or target sets "Edited by you" and applies the name rules;
   * an AI change makes it a suggestion again.
   */
  updateMapping(
    localKey: string,
    patch: Partial<Pick<Mapping, 'source' | 'targetContentType' | 'properties'>>,
    by: ChangeBy,
  ): void {
    const current = this.entries().find((entry) => entry.localKey === localKey)?.mapping;
    if (current && by === 'user' && unchanged(current, patch)) {
      return;
    }
    this.change(() => {
      this.edit(localKey, (mapping) => {
        const next: WorkingMapping = { ...mapping, ...patch };
        const sourceOrTarget =
          (patch.source && JSON.stringify(patch.source) !== JSON.stringify(mapping.source)) ||
          (patch.targetContentType && patch.targetContentType !== mapping.targetContentType);
        next.properties = userRows(next);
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
      });
      if (by === 'user' && patch.targetContentType !== undefined) {
        this.commitList(this.entries());
      } else {
        this.entries.set(this.entries().map((entry) => this.refreshRowZero(entry)));
      }
    });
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
   * and a changed id drops accepted flags. The name rules wait until the panel loses focus.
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
        const properties = this.withRowZero(mapping, userRows(mapping));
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
   * Applies AI operations in list order as one undo step. An operation on a mapping that changed after the
   * request (other rev, or created since) is dropped, and so is one on an id that no longer exists. Added
   * and updated mappings become "Suggested" with the AI marker; a move keeps the status. In suggest mode, an
   * add for a group that is no longer ticked or not in the set is dropped, and no group is created; in chat
   * mode, the name rules apply to the new targets.
   */
  applyAiOperations(
    operations: Operation[],
    requestRevs: Record<string, number>,
    mode: AiMode = { kind: 'chat' },
  ): AiApplyResult {
    const result: AiApplyResult = { applied: 0, dropped: [], deleted: [], droppedGroups: [] };
    if (operations.length === 0) {
      return result;
    }
    const setKeys = mode.kind === 'suggest' ? new Set(mode.set.map(groupKey)) : null;
    this.change(() => {
      let list = [...this.entries()];
      const find = (id: string) => list.findIndex((entry) => entry.mapping.id === id);
      const fresh = (entry: Entry) => requestRevs[entry.localKey] === entry.mapping.rev;
      for (const operation of operations) {
        if (operation.op === 'add') {
          const target = operation.mapping.targetContentType;
          if (setKeys) {
            const group = findGroup(this.groups(), target);
            if (!group || !group.ticked || !setKeys.has(groupKey(target))) {
              result.droppedGroups.push(target);
              continue;
            }
          }
          const mapping: WorkingMapping = {
            id: this.nextIdIn(list),
            targetContentType: target,
            source: operation.mapping.source,
            properties: operation.mapping.properties,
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
            properties: operation.mapping.properties,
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
      if (mode.kind === 'chat') {
        this.commitList(list);
      } else {
        this.entries.set(list.map((entry) => this.refreshRowZero(entry)));
      }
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
    const step = this.history.undo(this.snapshot());
    if (step) {
      this.undone.add(step.token);
      this.restore(step.state);
    }
  }

  redo(): void {
    const step = this.history.redo(this.snapshot());
    if (step) {
      this.restore(step.state);
    }
  }

  /** True once the step with this token was undone, also after a redo. */
  wasUndone(token: number): boolean {
    return this.undone.has(token);
  }

  // Helpers

  /** Row 0 and the user rows of a mapping: row 0 comes from the repository type of the mapping. */
  withRowZero(mapping: Pick<Mapping, 'targetContentType' | 'source'>, rows: PropertyRow[]): PropertyRow[] {
    return [contentTypeRow(mapping.targetContentType, mapping.source, this.groups()), ...rows];
  }

  private refreshRowZero(entry: Entry): Entry {
    const properties = this.withRowZero(entry.mapping, userRows(entry.mapping));
    return JSON.stringify(properties) === JSON.stringify(entry.mapping.properties)
      ? entry
      : { ...entry, mapping: { ...entry.mapping, properties } };
  }

  /** Sets the list with the name rules applied: group spelling, ticked and done groups, row 0. */
  private commitList(list: Entry[]): void {
    const next = applyNameRules(list, this.groups());
    this.groups.set(next.groups);
    this.entries.set(next.entries.map((entry) => this.refreshRowZero(entry)));
  }

  private withTarget(mapping: WorkingMapping, name: string): Partial<WorkingMapping> {
    const next = { ...mapping, targetContentType: name };
    return { targetContentType: name, properties: this.withRowZero(next, userRows(next)) };
  }

  private setGroup(name: string, change: (group: Group) => Group): void {
    const key = groupKey(name);
    this.groups.set(this.groups().map((group) => (groupKey(group.name) === key ? change(group) : group)));
  }

  private patchGroups(change: (groups: Group[]) => Group[]): void {
    this.groups.set(change(this.groups()));
    this.history.patch((snapshot) => {
      snapshot.groups = change(snapshot.groups);
    });
    this.entries.set(this.entries().map((entry) => this.refreshRowZero(entry)));
    this.bump();
  }

  private snapshot(): Snapshot {
    return { entries: this.entries(), groups: this.groups() };
  }

  private restore(state: Snapshot): void {
    const current = new Map(this.entries().map((entry) => [entry.localKey, entry.mapping.rev]));
    this.groups.set(state.groups);
    this.entries.set(
      state.entries.map((entry) => ({
        ...entry,
        mapping: { ...entry.mapping, rev: Math.max(entry.mapping.rev, current.get(entry.localKey) ?? 0) + 1 },
      })),
    );
    this.refreshHistory();
    this.bump();
  }

  /** Records the state before a change, applies it, and returns the token of the undo step. */
  private change(apply: () => void, group?: string): number {
    this.stepCounter += 1;
    const token = this.history.push(this.snapshot(), this.stepCounter, group);
    apply();
    this.refreshHistory();
    this.bump();
    return token;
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

/**
 * The name rules for mapping targets: a name that matches a group (shown or hidden) uses that group, with
 * its spelling; a group that a mapping now uses is ticked and marked as done; a valid name with no group
 * creates a ticked user group, marked as done. Names that are not valid are left for the user to fix.
 */
export function applyNameRules(entries: Entry[], groups: Group[]): { entries: Entry[]; groups: Group[] } {
  let nextGroups = [...groups];
  const nextEntries = entries.map((entry) => {
    const target = entry.mapping.targetContentType;
    if (!validGroupName(target)) {
      return entry;
    }
    const index = nextGroups.findIndex((group) => sameGroup(group.name, target));
    if (index < 0) {
      nextGroups = [...nextGroups, { name: target, origin: 'user', ticked: true, sources: [], suggestionsDone: true }];
      return entry;
    }
    const group = nextGroups[index];
    if (!group.ticked) {
      nextGroups[index] = { ...group, ticked: true, suggestionsDone: true };
    }
    return group.name === target
      ? entry
      : { ...entry, mapping: { ...entry.mapping, targetContentType: group.name, rev: entry.mapping.rev + 1 } };
  });
  return { entries: nextEntries, groups: nextGroups };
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
  /** Suggest mode: target names of adds for groups that are no longer ticked or not in the set. */
  droppedGroups: string[];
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
