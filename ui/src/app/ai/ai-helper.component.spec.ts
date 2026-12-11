import { TestBed } from '@angular/core/testing';
import { ApiService } from '../api/api.service';
import { AiResponse } from '../model/api';
import { WorkingMapping } from '../model/mapping';
import { MappingStore } from '../state/mapping-store';
import { baseProviders, SEED_CONFIG, SEED_SCHEMA, useEnglish } from '../testing/test-setup';
import { AiAssistant } from './ai-assistant';
import { AiHelperComponent } from './ai-helper.component';

function mapping(id: string, target: string, path: string): WorkingMapping {
  return {
    id,
    targetContentType: target,
    source: { signal: 'location', type: 'folder', path, includeSubfolders: true },
    properties: [{ sourceProperty: target, targetProperty: 'contentType', dataType: 'string', generated: true }],
    acceptedFlags: [],
    status: 'accepted',
    reasonKey: 'reason.manual',
    rev: 0,
  };
}

const AVAILABLE = { available: true, provider: 'Docker Model Runner', model: 'ai/gpt-oss' };

describe('AI helper', () => {
  let store: MappingStore;
  let respond: (response: AiResponse) => void;
  const api = {
    aiChat: jest.fn(),
    aiSuggest: jest.fn(),
  };

  beforeEach(() => {
    api.aiChat.mockReset().mockImplementation(() => new Promise<AiResponse>((resolve) => (respond = resolve)));
    api.aiSuggest.mockReset().mockImplementation(() => new Promise<AiResponse>((resolve) => (respond = resolve)));
    TestBed.configureTestingModule({
      imports: [AiHelperComponent],
      providers: [...baseProviders(), { provide: ApiService, useValue: api }],
    });
    useEnglish();
    store = TestBed.inject(MappingStore);
    store.config.set({ ...SEED_CONFIG, ai: AVAILABLE });
    store.loadIdentity('id', [], SEED_SCHEMA, [], null);
    store.activeConnectionId.set('c-1');
    store.applySuggestions([
      mapping('new-1', 'Contract', '/Sites/legal/documentLibrary/Contracts'),
      mapping('new-2', 'Invoice', '/Sites/finance/documentLibrary/Invoices'),
    ]);
  });

  const answer = (operations: AiResponse['operations']): AiResponse => ({
    available: true,
    reply: 'Done.',
    operations,
    invalid: [],
    notSure: [],
  });

  it('drops an update of a mapping that changed after the request, and lists it', async () => {
    const assistant = TestBed.inject(AiAssistant);
    const running = assistant.send('Rename things');
    const contract = store.entries()[0];
    store.updateMapping(contract.localKey, { targetContentType: 'Invoice' }, 'user');
    respond(
      answer([
        {
          op: 'update',
          id: 'm-1',
          mapping: { id: 'm-1', targetContentType: 'HR document', source: contract.mapping.source, properties: [] },
        },
      ]),
    );
    await running;
    expect(store.entries()[0].mapping.targetContentType).toBe('Invoice');
    const last = assistant.chat().at(-1)!;
    expect(last.notes).toContain('I did not apply 1 changes, because you changed those mappings while I was working.');
  });

  it('applies one response as one undo step, marks the changes, and restores a deletion at its index', async () => {
    const assistant = TestBed.inject(AiAssistant);
    const running = assistant.send('Clean up');
    respond(
      answer([
        { op: 'delete', id: 'm-1' },
        {
          op: 'add',
          mapping: {
            id: 'new-1',
            targetContentType: 'HR document',
            source: { signal: 'label', type: 'tag', tag: 'signed' },
            properties: [],
          },
        },
      ]),
    );
    await running;
    expect(store.entries().map((entry) => entry.mapping.id)).toEqual(['m-2', 'm-3']);
    expect(store.entries()[1].mapping).toEqual(
      expect.objectContaining({ status: 'suggested', editedBy: 'ai', reasonKey: 'reason.ai' }),
    );
    const deletion = assistant.chat().at(-1)!.deletions[0];
    expect(assistant.chat().at(-1)!.notes).toContain('I deleted "Contract" (#1).');

    assistant.restore(deletion);
    expect(store.entries().map((entry) => entry.mapping.targetContentType)).toEqual([
      'Contract',
      'Invoice',
      'HR document',
    ]);
    store.undo();
    expect(store.entries().map((entry) => entry.mapping.id)).toEqual(['m-2', 'm-3']);
    store.undo();
    expect(store.entries().map((entry) => entry.mapping.id)).toEqual(['m-1', 'm-2']);
  });

  it('hides the chips and the input when AI is not available', () => {
    store.config.set({ ...SEED_CONFIG, ai: { available: false, reason: 'not-configured', provider: '', model: '' } });
    const fixture = TestBed.createComponent(AiHelperComponent);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="ai-unavailable"]').textContent).toContain(
      'AI is not available: no AI model is configured',
    );
    expect(fixture.nativeElement.querySelector('[data-testid="ai-chips"]')).toBeNull();
    expect(fixture.nativeElement.querySelector('[data-testid="ai-input"]')).toBeNull();
  });

  it('shows the chips and sends a chip text as the message', () => {
    const fixture = TestBed.createComponent(AiHelperComponent);
    fixture.detectChanges();
    const chips = Array.from(fixture.nativeElement.querySelectorAll('[data-testid="ai-chip"]')) as HTMLElement[];
    expect(chips.map((chip) => chip.textContent?.trim())).toContain('Explain the flags');
    chips.find((chip) => chip.textContent?.includes('Explain'))!.click();
    expect(api.aiChat).toHaveBeenCalledWith(expect.objectContaining({ message: 'Explain the flags.' }));
    chips[0].click();
  });

  it('disables "Suggest more mappings" with a hint when no ticked group is without a mapping', () => {
    const fixture = TestBed.createComponent(AiHelperComponent);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="ai-chip-hint"]').textContent).toContain(
      'Every ticked group already has a mapping.',
    );
    store.loadIdentity('id', [], SEED_SCHEMA, [], null, [
      { name: 'Contract', origin: 'rules', ticked: true, sources: [], suggestionsDone: true },
    ]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="ai-chip-hint"]')).toBeNull();
    api.aiSuggest.mockClear();
    (fixture.nativeElement.querySelector('[data-testid="ai-chip"]') as HTMLElement).click();
    expect(api.aiSuggest).toHaveBeenCalledWith(expect.objectContaining({ set: ['Contract'], runMappingIds: [] }));
  });
});
