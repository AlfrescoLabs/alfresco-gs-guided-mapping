/** The export format and the working state. */

export type DataType = 'string' | 'integer' | 'decimal' | 'boolean' | 'date' | 'datetime';

export type Source =
  | { signal: 'location'; type: 'folder'; path: string; includeSubfolders: true }
  | { signal: 'type'; type: 'contentType'; contentType: string }
  | { signal: 'label'; type: 'tag'; tag: string }
  | { signal: 'label'; type: 'category'; path: string }
  | { signal: 'property'; type: 'property'; property: string; value: string };

export interface PropertyRow {
  sourceProperty: string;
  targetProperty: string;
  dataType: DataType;
  format?: string;
  generated?: true;
}

export type FlagSubject =
  { source: Source } | { property: string } | { otherMapping: string; otherSource: Source; order: 'before' | 'after' };

export interface AcceptedFlag {
  code: 'F1' | 'F2' | 'F3' | 'F6';
  subject: FlagSubject;
  acceptedAt: string;
}

export interface Mapping {
  id: string;
  targetContentType: string;
  source: Source;
  properties: PropertyRow[];
  acceptedFlags: AcceptedFlag[];
}

export interface RepositoryInfo {
  connector: string;
  product: string;
  version: string;
}

export interface MappingFile {
  formatVersion: 1;
  generatedAt?: string;
  repository?: RepositoryInfo;
  mappings: Mapping[];
}

export type ReviewStatus = 'suggested' | 'accepted';

/** A mapping with the fields the tool keeps while the user works. */
export interface WorkingMapping extends Mapping {
  status: ReviewStatus;
  reasonKey: string;
  reasonParams?: Record<string, string>;
  editedBy?: 'user' | 'ai' | null;
  rev: number;
}

export type GroupOrigin = 'rules' | 'ai' | 'user';

/**
 * A set of schema sources that the user wants to map to one target content type (the group name). The
 * sources are hints for the suggestions; only the mapping cards decide which items are mapped.
 */
export interface Group {
  name: string;
  origin: GroupOrigin;
  ticked: boolean;
  sources: Source[];
  repositoryType?: string;
  reason?: string;
  /** True once a suggestion run ran for the group, or a mapping edit created or ticked it. */
  suggestionsDone: boolean;
}

export interface WorkingState {
  formatVersion: 1;
  repository?: RepositoryInfo;
  mappings: WorkingMapping[];
  groups?: Group[];
}

/** A store entry: the mapping plus browser-only fields that are never sent. */
export interface Entry {
  localKey: string;
  mapping: WorkingMapping;
  outsideSchema: string[];
}

export function userRows(mapping: Mapping): PropertyRow[] {
  return mapping.properties.filter((row) => !row.generated);
}

export function sourceKey(source: Source): string {
  switch (source.type) {
    case 'folder':
      return `location|${source.path}|`;
    case 'contentType':
      return `type|${source.contentType}|`;
    case 'tag':
      return `tag|${source.tag}|`;
    case 'category':
      return `category|${source.path}|`;
    case 'property':
      return `property|${source.value}|${source.property}`;
  }
}
