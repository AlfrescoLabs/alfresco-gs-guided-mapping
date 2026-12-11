import { contentTypeRow } from './content-type-row';
import { Group, Source } from './mapping';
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
  const contracts: Source = {
    signal: 'location',
    type: 'folder',
    path: '/Sites/legal/documentLibrary/Contracts',
    includeSubfolders: true,
  };
  const group = (name: string, repositoryType?: string): Group => ({
    name,
    origin: 'rules',
    ticked: true,
    sources: [],
    ...(repositoryType ? { repositoryType } : {}),
    suggestionsDone: false,
  });

  it('uses the type source, else the repository type of the group, else the target name', () => {
    const typeSource: Source = { signal: 'type', type: 'contentType', contentType: 'acme:agreement' };
    expect(contentTypeRow('Contract', typeSource, [group('Contract', 'acme:contract')]).sourceProperty).toBe(
      'acme:agreement',
    );
    expect(contentTypeRow('contracts', contracts, [group('Contract', 'acme:contract')]).sourceProperty).toBe(
      'acme:contract',
    );
    expect(contentTypeRow('HR document', contracts, [group('HR document')]).sourceProperty).toBe('HR document');
    expect(contentTypeRow('Typed', contracts, []).sourceProperty).toBe('Typed');
  });
});
