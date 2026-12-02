import { Entry } from '../model/mapping';
import { UndoHistory } from './undo-history';

function entries(id: string): Entry[] {
  return [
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
  ];
}

describe('UndoHistory', () => {
  let time = 0;
  const history = () => new UndoHistory(() => time);

  beforeEach(() => (time = 0));

  it('groups JSON edits within one second', () => {
    const h = history();
    h.push(entries('m-1'), 'json');
    time = 500;
    h.push(entries('m-2'), 'json');
    expect(h.undo(entries('m-3'))?.[0].mapping.id).toBe('m-1');
    expect(h.canUndo()).toBe(false);
  });

  it('keeps edits 1.5 seconds apart as two steps', () => {
    const h = history();
    h.push(entries('m-1'), 'json');
    time = 1500;
    h.push(entries('m-2'), 'json');
    expect(h.undo(entries('m-3'))?.[0].mapping.id).toBe('m-2');
    expect(h.canUndo()).toBe(true);
  });

  it('undo then redo restores, and a new change clears redo', () => {
    const h = history();
    h.push(entries('m-1'));
    expect(h.undo(entries('m-2'))?.[0].mapping.id).toBe('m-1');
    expect(h.redo(entries('m-1'))?.[0].mapping.id).toBe('m-2');
    h.undo(entries('m-2'));
    h.push(entries('m-9'));
    expect(h.canRedo()).toBe(false);
  });

  it('dropped accepted flags do not come back', () => {
    const h = history();
    h.push(entries('m-1'));
    h.dropAcceptedFlags((key, flag) => key === 'k' && flag.code === 'F1');
    expect(h.undo(entries('m-2'))?.[0].mapping.acceptedFlags).toEqual([]);
  });
});
