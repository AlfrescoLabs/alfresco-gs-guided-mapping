import { HttpClient, HttpErrorResponse, HttpResponse } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom, Observable, Subject } from 'rxjs';
import {
  AddConnectionRequest,
  AiGroupsRequest,
  AiGroupsResponse,
  AiRequest,
  AiResponse,
  ApiErrorBody,
  CheckRequest,
  CheckResponse,
  ConfigResponse,
  ConnectionResponse,
  GroupsResponse,
  LookupResponse,
  SampleResponse,
  SchemaResponse,
  SuggestionsRequest,
  SuggestionsResponse,
} from '../model/api';
import { Source, WorkingState } from '../model/mapping';

/** An error answer of the service, with its text key. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly body: ApiErrorBody,
  ) {
    super(body.code);
  }

  get code(): string {
    return this.body.code;
  }

  get textKey(): string {
    return this.body.textKey;
  }
}

/** Typed calls to the service. A CSRF failure refreshes the token and retries once. */
@Injectable({ providedIn: 'root' })
export class ApiService {
  private readonly http = inject(HttpClient);

  /** Emits when the session ended or the connection is unknown, so the UI can ask to sign in again. */
  readonly signInNeeded = new Subject<ApiError>();

  config(): Promise<ConfigResponse> {
    return this.call(() => this.http.get<ConfigResponse>('/api/config'), false);
  }

  connections(): Promise<ConnectionResponse[]> {
    return this.call(() => this.http.get<ConnectionResponse[]>('/api/connections'));
  }

  addConnection(body: AddConnectionRequest): Promise<ConnectionResponse> {
    return this.call(() => this.http.post<ConnectionResponse>('/api/connections', body));
  }

  removeConnection(id: string): Promise<void> {
    return this.call(() => this.http.delete<void>(`/api/connections/${encodeURIComponent(id)}`));
  }

  readSchema(id: string): Promise<SchemaResponse> {
    return this.call(() => this.http.post<SchemaResponse>(`/api/connections/${encodeURIComponent(id)}/schema`, {}));
  }

  lookup(id: string, kind: 'location' | 'tag' | 'category' | 'property', value: string): Promise<LookupResponse> {
    return this.call(() =>
      this.http.post<LookupResponse>(`/api/connections/${encodeURIComponent(id)}/lookup`, { kind, value }),
    );
  }

  /** The groups the rules propose from the stored schema. */
  groups(id: string): Promise<GroupsResponse> {
    return this.call(() => this.http.post<GroupsResponse>(`/api/connections/${encodeURIComponent(id)}/groups`, {}));
  }

  aiGroups(body: AiGroupsRequest): Promise<AiGroupsResponse> {
    return this.call(() => this.http.post<AiGroupsResponse>('/api/ai/groups', body));
  }

  /** Rule suggestions for the groups of one suggestion run. */
  suggestions(id: string, body: SuggestionsRequest): Promise<SuggestionsResponse> {
    return this.call(() =>
      this.http.post<SuggestionsResponse>(`/api/connections/${encodeURIComponent(id)}/suggestions`, body),
    );
  }

  check(body: CheckRequest): Promise<CheckResponse> {
    return this.call(() => this.http.post<CheckResponse>('/api/check', body));
  }

  aiSuggest(body: AiRequest): Promise<AiResponse> {
    return this.call(() => this.http.post<AiResponse>('/api/ai/suggest', body));
  }

  aiChat(body: AiRequest): Promise<AiResponse> {
    return this.call(() => this.http.post<AiResponse>('/api/ai/chat', body));
  }

  sample(connectionId: string): Promise<SampleResponse> {
    return this.call(() => this.http.post<SampleResponse>('/api/sample', { connectionId }));
  }

  /** Returns the file text and its name from the Content-Disposition header. */
  async export(body: {
    connectionId: string;
    revision: number;
    baselineSampleId?: string | null;
    earlierSources: Source[];
    state: WorkingState;
  }): Promise<{ fileName: string; text: string }> {
    const response = await this.call<HttpResponse<string>>(() =>
      this.http.post('/api/export', body, { observe: 'response', responseType: 'text' }),
    );
    const disposition = response.headers.get('Content-Disposition') ?? '';
    const match = /filename="?([^";]+)"?/.exec(disposition);
    return { fileName: match ? match[1] : 'mapping.json', text: response.body ?? '' };
  }

  private async call<T>(request: () => Observable<T>, retryCsrf = true): Promise<T> {
    try {
      return await firstValueFrom(request());
    } catch (error) {
      const apiError = toApiError(error);
      if (retryCsrf && apiError.code === 'CSRF_INVALID') {
        await this.config().catch(() => undefined);
        return this.call(request, false);
      }
      if (apiError.code === 'SESSION_EXPIRED' || apiError.code === 'UNKNOWN_CONNECTION') {
        this.signInNeeded.next(apiError);
      }
      throw apiError;
    }
  }
}

export function toApiError(error: unknown): ApiError {
  if (error instanceof ApiError) {
    return error;
  }
  if (error instanceof HttpErrorResponse) {
    let body = error.error as ApiErrorBody | string | null;
    if (typeof body === 'string') {
      try {
        body = JSON.parse(body) as ApiErrorBody;
      } catch {
        body = null;
      }
    }
    if (body && typeof body === 'object' && 'code' in body) {
      return new ApiError(error.status, body);
    }
    return new ApiError(error.status, {
      code: error.status === 0 ? 'UNREACHABLE' : 'UNKNOWN',
      textKey: 'error.unknown',
    });
  }
  return new ApiError(0, { code: 'UNKNOWN', textKey: 'error.unknown' });
}
