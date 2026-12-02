import { TargetType } from '../model/api';
import { Entry, PropertyRow } from '../model/mapping';
import { quickChips } from './quick-chips';

const TARGETS: TargetType[] = [
  {
    name: 'Contract',
    synonyms: [],
    repositoryTypes: [],
    properties: [
      { name: 'country', title: 'Country', dataType: 'string' },
      { name: 'effectiveDate', title: 'Effective date', dataType: 'date' },
    ],
  },
  {
    name: 'Invoice',
    synonyms: [],
    repositoryTypes: [],
    properties: [
      { name: 'vendor', title: 'Vendor', dataType: 'string' },
      { name: 'effectiveDate', title: 'Effective date', dataType: 'date' },
    ],
  },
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
  it('gives the chips of the video', () => {
    const chips = quickChips(
      [
        entry('Contract', [
          ['acme:country', 'country'],
          ['acme:effectiveDate', 'effectiveDate'],
        ]),
        entry('Invoice', [['acme:vendor', 'vendor']]),
      ],
      TARGETS,
    );
    expect(chips.map((chip) => [chip.textKey, chip.params])).toEqual([
      ['ai.chip.more', {}],
      ['ai.chip.split', { targetPlural: 'contracts', property: 'country' }],
      ['ai.chip.add', { property: 'effective date', targetPlural: 'invoices' }],
      ['ai.chip.explain', {}],
    ]);
  });

  it('gives only the fixed chips without mappings', () => {
    expect(quickChips([], TARGETS).map((chip) => chip.textKey)).toEqual(['ai.chip.more', 'ai.chip.explain']);
  });
});
