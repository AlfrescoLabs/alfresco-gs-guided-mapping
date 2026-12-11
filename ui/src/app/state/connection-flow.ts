import { inject, Injectable } from '@angular/core';
import { AiAssistant } from '../ai/ai-assistant';
import { ApiService } from '../api/api.service';
import { AddConnectionRequest, ConnectionResponse } from '../model/api';
import { GroupFlow } from './group-flow';
import { ConnectionDescriptor, LocalPersistence, migrateSaved } from './local-persistence';
import { MappingStore } from './mapping-store';

/** Connect, switch, read the schema, disconnect and sign in again; keeps store and browser storage in step. */
@Injectable({ providedIn: 'root' })
export class ConnectionFlow {
  private readonly api = inject(ApiService);
  private readonly store = inject(MappingStore);
  private readonly persistence = inject(LocalPersistence);
  private readonly assistant = inject(AiAssistant);
  private readonly groupFlow = inject(GroupFlow);

  /** Descriptors in browser storage that the server session does not know (shown as "sign in again"). */
  signInAgain(): ConnectionDescriptor[] {
    const known = new Set(this.store.connections().map((connection) => connection.identity));
    return this.persistence.descriptors().filter((descriptor) => !known.has(descriptor.identity));
  }

  /** After a page load: lists the session's connections and restores the last active identity. */
  async init(): Promise<void> {
    const connections = await this.api.connections().catch(() => [] as ConnectionResponse[]);
    this.store.connections.set(connections);
    const identity = this.persistence.activeIdentity();
    if (!identity) {
      return;
    }
    this.restore(identity);
    const connection = connections.find((item) => item.identity === identity);
    this.store.activeConnectionId.set(connection ? connection.id : null);
  }

  async add(request: AddConnectionRequest): Promise<ConnectionResponse> {
    const connection = await this.api.addConnection(request);
    this.persistence.saveDescriptor({
      name: request.name,
      connector: request.connector,
      baseUrl: request.baseUrl,
      username: request.username,
      identity: connection.identity,
    });
    this.store.connections.set([...this.store.connections().filter((item) => item.id !== connection.id), connection]);
    this.select(connection);
    return connection;
  }

  /** The session ended: a new session first (GET /api/config gives a new CSRF token), then the connection. */
  async reauth(
    descriptor: ConnectionDescriptor,
    password: string,
    allowInsecureHttp: boolean,
  ): Promise<ConnectionResponse> {
    await this.api.config().catch(() => undefined);
    return this.add({
      name: descriptor.name,
      connector: descriptor.connector,
      baseUrl: descriptor.baseUrl,
      username: descriptor.username,
      password,
      allowInsecureHttp,
    });
  }

  /** Switches to a connection of this session; the state of its identity is loaded, the undo history cleared. */
  select(connection: ConnectionResponse): void {
    if (this.store.identity() !== connection.identity) {
      this.restore(connection.identity);
    }
    this.store.activeConnectionId.set(connection.id);
    this.persistence.setActiveIdentity(connection.identity);
  }

  async readSchema(): Promise<void> {
    const id = this.store.activeConnectionId();
    if (!id) {
      return;
    }
    const response = await this.api.readSchema(id);
    this.store.setSchema(response.schema);
    void this.groupFlow.afterSchemaRead();
  }

  /** Removes the connection and its descriptor. The saved mappings of the identity stay for a later sign-in. */
  async disconnect(): Promise<void> {
    const connection = this.store.activeConnection();
    if (!connection) {
      return;
    }
    await this.api.removeConnection(connection.id).catch(() => undefined);
    this.persistence.removeDescriptor(connection.identity);
    this.persistence.setActiveIdentity(null);
    this.store.connections.set(this.store.connections().filter((item) => item.id !== connection.id));
    this.store.activeConnectionId.set(null);
    this.groupFlow.reset();
    this.store.loadIdentity(null, [], null, [], null);
  }

  /**
   * Loads the saved state of an identity. A state of version 0.1.1 gets its groups here; its rule and AI
   * groups come with the next schema read.
   */
  private restore(identity: string): void {
    this.assistant.clear();
    this.groupFlow.reset();
    const saved = this.persistence.load(identity);
    const migrated = saved ? migrateSaved(saved) : { entries: [], groups: [], changed: false };
    this.store.loadIdentity(
      identity,
      migrated.entries,
      saved?.schema ?? null,
      saved?.previousSchemaSources ?? [],
      saved?.baselineSampleId ?? null,
      migrated.groups,
    );
    if (migrated.changed) {
      this.persistence.report('storage.namesChanged');
    }
  }
}
