import { clone } from '../model/clone';
import { AcceptedFlag, Entry } from '../model/mapping';

const MAX = 100;
const GROUP_MS = 1000;

/**
 * A linear undo history for one connection identity. Snapshots are deep copies of the store
 * entries. JSON panel edits within one second are one step. The store applies undo and redo as
 * new changes (new revisions), so revision numbers never go down.
 */
export class UndoHistory {
  private past: Entry[][] = [];
  private future: Entry[][] = [];
  private lastGroup: string | null = null;
  private lastTime = 0;

  constructor(private readonly now: () => number = () => Date.now()) {}

  /** Records the entries before a change. A change in the same group within one second merges. */
  push(before: Entry[], group?: string): void {
    const time = this.now();
    const merge = group !== undefined && group === this.lastGroup && time - this.lastTime < GROUP_MS;
    if (!merge) {
      this.past.push(clone(before));
      if (this.past.length > MAX) {
        this.past.shift();
      }
    }
    this.lastGroup = group ?? null;
    this.lastTime = time;
    this.future = [];
  }

  undo(current: Entry[]): Entry[] | null {
    const previous = this.past.pop();
    if (!previous) {
      return null;
    }
    this.future.push(clone(current));
    this.lastGroup = null;
    return previous;
  }

  redo(current: Entry[]): Entry[] | null {
    const next = this.future.pop();
    if (!next) {
      return null;
    }
    this.past.push(clone(current));
    this.lastGroup = null;
    return next;
  }

  canUndo(): boolean {
    return this.past.length > 0;
  }

  canRedo(): boolean {
    return this.future.length > 0;
  }

  /** Removes accepted flags from every snapshot, so undo cannot bring back a reset flag. */
  dropAcceptedFlags(matches: (localKey: string, flag: AcceptedFlag) => boolean): void {
    for (const snapshot of [...this.past, ...this.future]) {
      for (const entry of snapshot) {
        entry.mapping.acceptedFlags = entry.mapping.acceptedFlags.filter((flag) => !matches(entry.localKey, flag));
      }
    }
  }

  clear(): void {
    this.past = [];
    this.future = [];
    this.lastGroup = null;
  }
}
