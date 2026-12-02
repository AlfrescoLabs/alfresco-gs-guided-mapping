import { Injectable } from '@angular/core';
import { RepositorySchema } from '../model/api';
import { Entry, Source } from '../model/mapping';

export const VERSION = 'v1';
const PREFIX = `gm:${VERSION}:`;
const CONNECTIONS = `${PREFIX}connections`;
const ACTIVE = `${PREFIX}active`;
const STATE = `${PREFIX}state:`;

/** A saved connection without its password. */
export interface ConnectionDescriptor {
  name: string;
  connector: string;
  baseUrl: string;
  username: string;
  identity: string;
}

export interface SavedState {
  entries: Entry[];
  schema: RepositorySchema | null;
  previousSchemaSources: Source[];
  baselineSampleId: string | null;
  lastUsed: number;
}

export type StorageWarning = 'storage.otherTab' | 'storage.evicted' | 'storage.unknownVersion' | 'storage.full';

/** Browser local storage for descriptors and the state of each connection identity. */
@Injectable({ providedIn: 'root' })
export class LocalPersistence {
  private storage: Storage = window.localStorage;
  private listeners: ((warning: StorageWarning) => void)[] = [];

  constructor() {
    window.addEventListener('storage', (event) => {
      if (event.key && event.key.startsWith(PREFIX)) {
        this.warn('storage.otherTab');
      }
    });
  }

  /** For tests: use another storage. */
  use(storage: Storage): void {
    this.storage = storage;
  }

  onWarning(listener: (warning: StorageWarning) => void): void {
    this.listeners.push(listener);
  }

  /** True when saved data of another tool version exists; that data is not loaded. */
  hasOtherVersion(): boolean {
    for (let i = 0; i < this.storage.length; i++) {
      const key = this.storage.key(i);
      if (key && key.startsWith('gm:') && !key.startsWith(PREFIX)) {
        return true;
      }
    }
    return false;
  }

  descriptors(): ConnectionDescriptor[] {
    return this.read<ConnectionDescriptor[]>(CONNECTIONS) ?? [];
  }

  saveDescriptor(descriptor: ConnectionDescriptor): void {
    const list = this.descriptors().filter((item) => item.identity !== descriptor.identity);
    this.write(CONNECTIONS, [...list, descriptor]);
  }

  /** "Disconnect": removes the descriptor only; the saved mappings stay for a later sign-in. */
  removeDescriptor(identity: string): void {
    this.write(
      CONNECTIONS,
      this.descriptors().filter((item) => item.identity !== identity),
    );
  }

  activeIdentity(): string | null {
    return this.read<string>(ACTIVE);
  }

  setActiveIdentity(identity: string | null): void {
    this.write(ACTIVE, identity);
  }

  load(identity: string): SavedState | null {
    return this.read<SavedState>(STATE + identity);
  }

  save(identity: string, state: Omit<SavedState, 'lastUsed'>): void {
    this.write(STATE + identity, { ...state, lastUsed: Date.now() }, identity);
  }

  private read<T>(key: string): T | null {
    const text = this.storage.getItem(key);
    if (text === null) {
      return null;
    }
    try {
      return JSON.parse(text) as T;
    } catch {
      return null;
    }
  }

  private write(key: string, value: unknown, currentIdentity?: string): void {
    const text = JSON.stringify(value);
    try {
      this.storage.setItem(key, text);
    } catch {
      if (this.evictOldest(currentIdentity)) {
        try {
          this.storage.setItem(key, text);
          this.warn('storage.evicted');
          return;
        } catch {
          // Fall through.
        }
      }
      this.warn('storage.full');
    }
  }

  /** Removes the saved state with the oldest use, except the current identity. */
  private evictOldest(currentIdentity?: string): boolean {
    let oldestKey: string | null = null;
    let oldest = Number.MAX_SAFE_INTEGER;
    for (let i = 0; i < this.storage.length; i++) {
      const key = this.storage.key(i);
      if (!key || !key.startsWith(STATE) || key === STATE + currentIdentity) {
        continue;
      }
      const state = this.read<SavedState>(key);
      if (state && state.lastUsed < oldest) {
        oldest = state.lastUsed;
        oldestKey = key;
      }
    }
    if (oldestKey) {
      this.storage.removeItem(oldestKey);
      return true;
    }
    return false;
  }

  private warn(warning: StorageWarning): void {
    this.listeners.forEach((listener) => listener(warning));
  }
}
