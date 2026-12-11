import { Entry, Group, PropertyRow } from '../model/mapping';
import { quickChips } from './quick-chips';

const GROUPS: Group[] = [
  { name: 'Contract', origin: 'rules', ticked: true, sources: [], suggestionsDone: true },
  { name: 'Invoice', origin: 'rules', ticked: true, sources: [], suggestionsDone: true },
];

function entry(target: string, rows: [string, string][]): Entry {
  const properties: PropertyRow[] = [
    { sourceProperty: target, targetProperty: 'contentType', dataType: 'string', generated: true },
    ...rows.map(([source, name]) => ({ sourceProperty: source, targetProperty: name, dataType: 'string' as const })),
  ];
  return {
    localKey: target,
    outsideSchema: [],
    mapping: {
      id: 'm-1',
      targetContentType: target,
      source: { signal: 'type', type: 'contentType', contentType: 'acme:' + target.toLowerCase() },
      properties,
      acceptedFlags: [],
      status: 'accepted',
      reasonKey: 'reason.manual',
      rev: 1,
    },
  };
}

describe('quickChips', () => {
  it('gives the default chips', () => {
    const chips = quickChips(
      [
        entry('Contract', [
          ['acme:country', 'country'],
          ['acme:effectiveDate', 'effectiveDate'],
        ]),
        entry('Invoice', [['acme:vendor', 'vendor']]),
      ],
      GROUPS,
    );
    expect(chips.map((chip) => [chip.textKey, chip.params])).toEqual([
      ['ai.chip.more', {}],
      ['ai.chip.split', { targetPlural: 'contracts', property: 'country' }],
      ['ai.chip.explain', {}],
    ]);
  });

  it('"Suggest more mappings" is disabled when every ticked group has a mapping', () => {
    const entries = [entry('Contract', []), entry('Invoice', [])];
    expect(quickChips(entries, GROUPS)[0].disabledKey).toBe('ai.chip.more.empty');
    expect(quickChips([entry('Contract', [])], GROUPS)[0].disabledKey).toBeUndefined();
  });

  it('gives only the fixed chips without mappings', () => {
    expect(quickChips([], GROUPS).map((chip) => chip.textKey)).toEqual(['ai.chip.more', 'ai.chip.explain']);
  });
});
