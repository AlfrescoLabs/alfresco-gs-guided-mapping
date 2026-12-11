import { buildSource, defaultFormat, displayPath, lowerCamel, sourceValue, targetNameFor } from './sources';

describe('sources', () => {
  it('names a new row like TargetPropertyNames.java', () => {
    expect(targetNameFor({ qname: 'cm:created', title: 'Created Date' })).toBe('createdDate');
    expect(targetNameFor({ qname: 'acme:contractType', title: 'Contract type' })).toBe('contractType');
    expect(targetNameFor({ qname: 'acme:invoiceDate', title: 'acme:invoiceDate' })).toBe('invoiceDate');
    expect(targetNameFor({ qname: 'acme:keiyaku', title: '\u5951\u7d04' })).toBe('keiyaku');
    expect(lowerCamel('Invoice date')).toBe('invoiceDate');
  });

  it('gives the default formats', () => {
    expect(defaultFormat('datetime')).toBe("yyyy-MM-dd'T'HH:mm:ssXXX");
    expect(defaultFormat('date')).toBe('yyyy-MM-dd');
    expect(defaultFormat('string')).toBeUndefined();
  });

  it('builds sources and shows paths', () => {
    const tag = buildSource('label', 'tag:signed');
    expect(tag).toEqual({ signal: 'label', type: 'tag', tag: 'signed' });
    expect(sourceValue(tag!)).toBe('tag:signed');
    expect(buildSource('property', 'cm:author', '')).toBeNull();
    expect(buildSource('property', 'cm:author', ' Lilian ')).toEqual({
      signal: 'property',
      type: 'property',
      property: 'cm:author',
      value: 'Lilian',
    });
    expect(displayPath('/Sites/legal/documentLibrary/Contracts')).toBe('legal / Contracts');
    expect(displayPath('/Shared/Policies')).toBe('Shared / Policies');
  });
});
