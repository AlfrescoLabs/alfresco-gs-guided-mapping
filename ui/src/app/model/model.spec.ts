import { contentTypeRow } from './content-type-row';
import { formatEstimate, formatIndexCount } from './format';
import { normaliseName } from './name-normaliser';

describe('format', () => {
  it('formats estimates with two significant digits', () => {
    expect(formatEstimate(662_413_027)).toBe('660 million');
    expect(formatEstimate(1_234_567_890)).toBe('1.2 billion');
    expect(formatEstimate(4_512)).toBe('4.5 thousand');
    expect(formatEstimate(873)).toBe('870');
    expect(formatEstimate(999)).toBe('1 thousand');
    expect(formatEstimate(2_000_000)).toBe('2 million');
    expect(formatEstimate(0)).toBe('0');
  });

  it('groups index counts', () => {
    expect(formatIndexCount(662_413_027)).toBe('662,413,027');
    expect(formatIndexCount(1000)).toBe('1,000');
  });
});

describe('normaliseName (same cases as NameNormaliserTest)', () => {
  it('normalises like the server', () => {
    expect(normaliseName('Contracts')).toBe(normaliseName('contract'));
    expect(normaliseName('acme:invoice')).toBe('invoice');
    expect(normaliseName('HR files')).toBe(normaliseName('hr file'));
    expect(normaliseName('Categories')).toBe('category');
    expect(normaliseName('bus')).toBe('bus');
    expect(normaliseName('createdDate')).toBe(normaliseName('Created Date'));
  });
});

describe('contentTypeRow (same cases as ContentTypeRowTest)', () => {
  const target = (name: string, synonyms: string[], repositoryTypes: string[]) => ({
    name,
    synonyms,
    repositoryTypes,
    properties: [],
  });

  it('uses the explicit link, the name match, the first QName, or the target name', () => {
    expect(contentTypeRow(target('Contract', [], ['acme:agreement']), ['acme:contract']).sourceProperty).toBe(
      'acme:agreement',
    );
    expect(contentTypeRow(target('Invoice', [], []), ['acme:contract', 'acme:invoice']).sourceProperty).toBe(
      'acme:invoice',
    );
    expect(
      contentTypeRow(target('Invoice', ['bill'], []), ['zeta:invoice', 'acme:bill', 'beta:invoice']).sourceProperty,
    ).toBe('acme:bill');
    expect(contentTypeRow(target('HR document', ['personnel'], []), ['acme:contract']).sourceProperty).toBe(
      'HR document',
    );
  });
});
