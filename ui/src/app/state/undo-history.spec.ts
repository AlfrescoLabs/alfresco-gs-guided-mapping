import { Group } from '../model/mapping';
import { Snapshot, UndoHistory } from './undo-history';

function state(id: string, groups: Group[] = []): Snapshot {
  return {
    entries: [
      {
        localKey: 'k',
        outsideSchema: [],
        mapping: {
          id,
          targetContentType: 'Contract',
          source: { signal: 'type', type: 'contentType', contentType: 'acme:contract' },
          properties: [],
          acceptedFlags: [{ code: 'F1', subject: { property: 'x' }, acceptedAt: 't' }],
          status: 'accepted',
          reasonKey: 'reason.manual',
          rev: 1,
        },
      },
    ],
    groups,
  };
}

const CONTRACT: Group = { name: 'Contract', origin: 'rules', ticked: true, sources: [], suggestionsDone: false };

describe('UndoHistory', () => {
  let time = 0;
  const history = () => new UndoHistory(() => time);

  beforeEach(() => (time = 0));

  it('groups JSON edits within one second, with the token of the first step', () => {
    const h = history();
    expect(h.push(state('m-1'), 1, 'json')).toBe(1);
    time = 500;
    expect(h.push(state('m-2'), 2, 'json')).toBe(1);
    const step = h.undo(state('m-3'));
    expect(step?.state.entries[0].mapping.id).toBe('m-1');
    expect(step?.token).toBe(1);
    expect(h.canUndo()).toBe(false);
  });

  it('keeps edits 1.5 seconds apart as two steps', () => {
    const h = history();
    h.push(state('m-1'), 1, 'json');
    time = 1500;
    expect(h.push(state('m-2'), 2, 'json')).toBe(2);
    expect(h.undo(state('m-3'))?.state.entries[0].mapping.id).toBe('m-2');
    expect(h.canUndo()).toBe(true);
  });

  it('undo then redo restores, and a new change clears redo', () => {
    const h = history();
    h.push(state('m-1'), 1);
    expect(h.undo(state('m-2'))?.state.entries[0].mapping.id).toBe('m-1');
    const redo = h.redo(state('m-1'));
    expect(redo?.state.entries[0].mapping.id).toBe('m-2');
    expect(redo?.token).toBe(1);
    h.undo(state('m-2'));
    h.push(state('m-9'), 2);
    expect(h.canRedo()).toBe(false);
  });

  it('snapshots hold the groups', () => {
    const h = history();
    h.push(state('m-1', [CONTRACT]), 1);
    expect(h.undo(state('m-2'))?.state.groups).toEqual([CONTRACT]);
  });

  it('a patch reaches every snapshot, so groups that arrive later stay after undo', () => {
    const h = history();
    h.push(state('m-1', [CONTRACT]), 1);
    const ai: Group = { name: 'Contract EMEA', origin: 'ai', ticked: false, sources: [], suggestionsDone: false };
    h.patch((snapshot) => {
      snapshot.groups = [...snapshot.groups, ai];
    });
    expect(h.undo(state('m-2'))?.state.groups).toEqual([CONTRACT, ai]);
  });

  it('dropped accepted flags do not come back', () => {
    const h = history();
    h.push(state('m-1'), 1);
    h.dropAcceptedFlags((key, flag) => key === 'k' && flag.code === 'F1');
    expect(h.undo(state('m-2'))?.state.entries[0].mapping.acceptedFlags).toEqual([]);
  });
});
