import { PropertyItem, RepositorySchema, TargetType } from './api';
import { DataType, Source } from './mapping';
import { normaliseName } from './name-normaliser';

/** The four values of the "From" select. */
export type SourceKind = 'location' | 'type' | 'label' | 'property';

export const SOURCE_KINDS: SourceKind[] = ['location', 'type', 'label', 'property'];

export const DATA_TYPES: DataType[] = ['string', 'integer', 'decimal', 'boolean', 'date', 'datetime'];

/** Default formats for date and datetime properties. */
export function defaultFormat(dataType: DataType): string | undefined {
  if (dataType === 'date') {
    return 'yyyy-MM-dd';
  }
  if (dataType === 'datetime') {
    return "yyyy-MM-dd'T'HH:mm:ssXXX";
  }
  return undefined;
}

export function kindOf(source: Source): SourceKind {
  return source.signal;
}

/** One option of a source select: the value stored in the mapping and the text shown. */
export interface SourceOption {
  value: string;
  label: string;
}

/** Options for a kind; label values are prefixed with {@code tag:} or {@code category:}. */
export function sourceOptions(kind: SourceKind, schema: RepositorySchema | null): SourceOption[] {
  if (!schema) {
    return [];
  }
  switch (kind) {
    case 'location':
      return schema.locations.map((item) => ({ value: item.path, label: item.display }));
    case 'type':
      return schema.types.map((item) => ({ value: item.qname, label: item.title || item.qname }));
    case 'label':
      return [
        ...schema.tags.map((item) => ({ value: 'tag:' + item.name, label: item.name })),
        ...schema.categories.map((item) => ({ value: 'category:' + item.path, label: item.path })),
      ];
    case 'property':
      return schema.properties.map((item) => ({ value: item.qname, label: item.title || item.qname }));
  }
}

/** The option value of a source (see {@link sourceOptions}). */
export function sourceValue(source: Source): string {
  switch (source.type) {
    case 'folder':
      return source.path;
    case 'contentType':
      return source.contentType;
    case 'tag':
      return 'tag:' + source.tag;
    case 'category':
      return 'category:' + source.path;
    case 'property':
      return source.property;
  }
}

/** Builds a source from the form values, or null when it is not complete. */
export function buildSource(kind: SourceKind, value: string, propertyValue = ''): Source | null {
  if (!value) {
    return null;
  }
  switch (kind) {
    case 'location':
      return { signal: 'location', type: 'folder', path: value, includeSubfolders: true };
    case 'type':
      return { signal: 'type', type: 'contentType', contentType: value };
    case 'label':
      if (value.startsWith('tag:')) {
        return { signal: 'label', type: 'tag', tag: value.substring(4) };
      }
      if (value.startsWith('category:')) {
        return { signal: 'label', type: 'category', path: value.substring(9) };
      }
      return null;
    case 'property':
      return propertyValue.trim() === ''
        ? null
        : { signal: 'property', type: 'property', property: value, value: propertyValue.trim() };
  }
}

/** The text of a source on a card: {@code legal / Contracts}, {@code Contract}, {@code Author = Lilian}. */
export function sourceLabel(source: Source, schema: RepositorySchema | null): string {
  if (source.type === 'property') {
    return `${propertyTitle(source.property, schema)} = ${source.value}`;
  }
  const value = sourceValue(source);
  const option = sourceOptions(source.signal, schema).find((item) => item.value === value);
  if (option) {
    return option.label;
  }
  if (source.type === 'folder') {
    return displayPath(source.path);
  }
  return value.replace(/^(tag|category):/, '');
}

/** {@code /Sites/legal/documentLibrary/Contracts} gives {@code legal / Contracts}. */
export function displayPath(path: string): string {
  const site = /^\/Sites\/([^/]+)\/documentLibrary(\/.*)?$/.exec(path);
  const parts = site ? [site[1], ...(site[2] ?? '').split('/')] : path.split('/');
  return parts.filter((part) => part !== '').join(' / ');
}

export function propertyTitle(qname: string, schema: RepositorySchema | null): string {
  return schema?.properties.find((item) => item.qname === qname)?.title || qname;
}

export function findProperty(qname: string, schema: RepositorySchema | null): PropertyItem | undefined {
  return schema?.properties.find((item) => item.qname === qname);
}

/** The target name of a new row: the target type's property with the same normalised name, else lower camel case. */
export function targetNameFor(property: { qname: string; title: string }, target: TargetType | undefined): string {
  const names = [normaliseName(property.title), normaliseName(property.qname)];
  const match = target?.properties.find(
    (item) => names.includes(normaliseName(item.name)) || names.includes(normaliseName(item.title)),
  );
  return match ? match.name : lowerCamel(property.title || localName(property.qname));
}

export function lowerCamel(text: string): string {
  const words = text
    .split(/[^A-Za-z0-9]+/)
    .filter((word) => word !== '')
    .map((word) => word.toLowerCase());
  return words.map((word, i) => (i === 0 ? word : word[0].toUpperCase() + word.substring(1))).join('');
}

function localName(qname: string): string {
  const colon = qname.indexOf(':');
  return colon < 0 ? qname : qname.substring(colon + 1);
}
