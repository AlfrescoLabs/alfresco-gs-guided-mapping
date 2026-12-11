import { clone } from '../model/clone';
import { AcceptedFlag, Entry, Group } from '../model/mapping';

const MAX = 100;
const GROUP_MS = 1000;

/** What one undo step restores: the store entries and the groups. */
export interface Snapshot {
  entries: Entry[];
  groups: Group[];
}

/** One step: the state before the change, and the token of the change. */
export interface Step {
  state: Snapshot;
  token: number;
}

/**
 * A linear undo history for one connection identity. Snapshots are deep copies of the store entries and
 * groups. JSON panel edits within one second are one step. The store applies undo and redo as new changes
 * (new revisions), so revision numbers never go down.
 */
export class UndoHistory {
  private past: Step[] = [];
  private future: Step[] = [];
  private lastGroup: string | null = null;
  private lastTime = 0;

  constructor(private readonly now: () => number = () => Date.now()) {}

  /**
   * Records the state before a change and returns the token of the step. A change in the same group within
   * one second merges with the last step and gets its token.
   */
  push(before: Snapshot, token: number, group?: string): number {
    const time = this.now();
    const merge =
      group !== undefined && group === this.lastGroup && time - this.lastTime < GROUP_MS && this.past.length > 0;
    let used = token;
    if (merge) {
      used = this.past[this.past.length - 1].token;
    } else {
      this.past.push({ state: clone(before), token });
      if (this.past.length > MAX) {
        this.past.shift();
      }
    }
    this.lastGroup = group ?? null;
    this.lastTime = time;
    this.future = [];
    return used;
  }

  /** The step that is undone (its state and token), or null. */
  undo(current: Snapshot): Step | null {
    const previous = this.past.pop();
    if (!previous) {
      return null;
    }
    this.future.push({ state: clone(current), token: previous.token });
    this.lastGroup = null;
    return previous;
  }

  redo(current: Snapshot): Step | null {
    const next = this.future.pop();
    if (!next) {
      return null;
    }
    this.past.push({ state: clone(current), token: next.token });
    this.lastGroup = null;
    return next;
  }

  canUndo(): boolean {
    return this.past.length > 0;
  }

  canRedo(): boolean {
    return this.future.length > 0;
  }

  /** Changes every snapshot in place, for changes that are not undo steps (new groups, reset flags). */
  patch(change: (snapshot: Snapshot) => void): void {
    [...this.past, ...this.future].forEach((step) => change(step.state));
  }

  /** Removes accepted flags from every snapshot, so undo cannot bring back a reset flag. */
  dropAcceptedFlags(matches: (localKey: string, flag: AcceptedFlag) => boolean): void {
    this.patch((snapshot) => {
      for (const entry of snapshot.entries) {
        entry.mapping.acceptedFlags = entry.mapping.acceptedFlags.filter((flag) => !matches(entry.localKey, flag));
      }
    });
  }

  clear(): void {
    this.past = [];
    this.future = [];
    this.lastGroup = null;
  }
}
