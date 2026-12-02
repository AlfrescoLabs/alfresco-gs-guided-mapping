import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ApiError, ApiService } from './api.service';

describe('ApiService', () => {
  let api: ApiService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(ApiService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  const flush = () => new Promise((resolve) => setTimeout(resolve, 0));

  it('calls the right paths', async () => {
    const schema = api.readSchema('c 1');
    http
      .expectOne({ method: 'POST', url: '/api/connections/c%201/schema' })
      .flush({ schema: {}, counts: {}, caps: [] });
    await schema;
    const remove = api.removeConnection('c-1');
    http.expectOne({ method: 'DELETE', url: '/api/connections/c-1' }).flush(null);
    await remove;
    const sample = api.sample('c-1');
    const request = http.expectOne({ method: 'POST', url: '/api/sample' });
    expect(request.request.body).toEqual({ connectionId: 'c-1' });
    request.flush({ sampleId: 's' });
    await sample;
  });

  it('maps error bodies to ApiError and reports a lost session', async () => {
    const events: ApiError[] = [];
    api.signInNeeded.subscribe((error) => events.push(error));
    const call = api.connections();
    http
      .expectOne('/api/connections')
      .flush({ code: 'SESSION_EXPIRED', textKey: 'error.sessionExpired' }, { status: 401, statusText: 'Unauthorized' });
    await expect(call).rejects.toMatchObject({ code: 'SESSION_EXPIRED', textKey: 'error.sessionExpired', status: 401 });
    expect(events.length).toBe(1);
  });

  it('retries once after a CSRF failure', async () => {
    const call = api.connections();
    http
      .expectOne('/api/connections')
      .flush({ code: 'CSRF_INVALID', textKey: 'error.csrf' }, { status: 403, statusText: 'Forbidden' });
    await flush();
    http.expectOne('/api/config').flush({});
    await flush();
    http
      .expectOne('/api/connections')
      .flush({ code: 'CSRF_INVALID', textKey: 'error.csrf' }, { status: 403, statusText: 'Forbidden' });
    await expect(call).rejects.toMatchObject({ code: 'CSRF_INVALID' });
  });

  it('reads the export file name from the header', async () => {
    const call = api.export({
      connectionId: 'c',
      revision: 1,
      earlierSources: [],
      state: { formatVersion: 1, mappings: [] },
    });
    http
      .expectOne('/api/export')
      .flush('{"formatVersion":1}', { headers: { 'Content-Disposition': 'attachment; filename="mapping-2026.json"' } });
    await expect(call).resolves.toEqual({ fileName: 'mapping-2026.json', text: '{"formatVersion":1}' });
  });
});
