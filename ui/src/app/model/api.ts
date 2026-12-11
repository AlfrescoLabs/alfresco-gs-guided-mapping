/** REST bodies of the service. */
import { DataType, FlagSubject, Group, PropertyRow, Source, WorkingMapping, WorkingState } from './mapping';

export interface NamingRow {
  signal: string;
  hint: string;
  values: Record<string, string>;
}

export interface SchemaLimits {
  maxFolders: number;
  maxFolderDepth: number;
  maxTags: number;
  maxCategoryNodes: number;
  maxCategoryDepth: number;
  pageSize: number;
}

export interface AiStatus {
  available: boolean;
  reason?: string;
  provider: string;
  model: string;
}

export interface ConfigResponse {
  namingTable: NamingRow[];
  connectors: { id: string; namingColumn: string }[];
  ai: AiStatus;
  limits: SchemaLimits;
}

export interface AddConnectionRequest {
  name: string;
  connector: string;
  baseUrl: string;
  username: string;
  password: string;
  allowInsecureHttp: boolean;
}

export interface ConnectionResponse {
  id: string;
  identity: string;
  name: string;
  product: string;
  version: string;
  host: string;
  readAs: string;
  warnings: ('loopback-host' | 'insecure-http')[];
}

export interface LocationItem {
  nodeId: string;
  path: string;
  display: string;
  depth: number;
}

export interface TypeItem {
  qname: string;
  title: string;
  parent: string | null;
  mandatoryAspects: string[];
  properties: string[];
}

export interface PropertyItem {
  qname: string;
  title: string;
  dataType: DataType;
  repositoryType: string;
  owner: { kind: 'TYPE' | 'ASPECT' | 'COMMON'; qname?: string | null };
  tokenised: string;
}

export interface TagItem {
  id: string;
  name: string;
}

export interface CategoryItem {
  id: string;
  path: string;
  parentId?: string | null;
}

export interface CapHit {
  cap: 'FOLDERS' | 'TAGS' | 'CATEGORIES';
  limit: number;
  level?: number | null;
}

export interface RepositorySchema {
  locations: LocationItem[];
  types: TypeItem[];
  aspects: { qname: string; title: string; properties: string[] }[];
  properties: PropertyItem[];
  tags: TagItem[];
  categories: CategoryItem[];
  caps: CapHit[];
  approximateTotals: boolean;
}

export interface SchemaResponse {
  schema: RepositorySchema;
  counts: { locations: number; types: number; properties: number; labels: number };
  caps: CapHit[];
}

export interface LookupResponse {
  found: boolean;
  item?: LocationItem | TagItem | CategoryItem | PropertyItem | null;
  outsideSchema: boolean;
}

export interface CheckRequest {
  connectionId: string;
  revision: number;
  mode: 'review' | 'export';
  baselineSampleId?: string | null;
  earlierSources: Source[];
  state: WorkingState;
}

export interface FlagTarget {
  kind: 'source' | 'property' | 'id';
  value: string;
}

export interface Flag {
  code: 'F0' | 'F1' | 'F2' | 'F3' | 'F4' | 'F5' | 'F6' | 'F7';
  variant?: string;
  subject?: FlagSubject;
  target?: FlagTarget;
  textKey: string;
  params: Record<string, string>;
  actions: string[];
  acceptable: boolean;
  accepted: boolean;
}

export interface CountView {
  index?: number;
  estimate?: number;
  unavailable?: boolean;
  sampleSize: number;
}

export interface MappingCheck {
  index: number;
  id: string;
  status: 'ready' | 'toResolve';
  openCount: number;
  descriptionKey: string;
  descriptionParams: Record<string, string>;
  count: CountView | null;
  flags: Flag[];
  preview: { name: string; path: string; values: Record<string, string> }[];
}

export interface CheckResponse {
  revision: number;
  sampleId: string | null;
  sampleSize: number | null;
  total: number | null;
  sampleMethod: 'dbid' | 'offset' | null;
  openFlags: number;
  resetAcceptedFlags: { index: number; mappingId: string; code: string; subject: FlagSubject }[];
  notes: string[];
  /** The offset sampling limit for note.offsetLimit; null unless that method was used. */
  offsetLimit?: number | null;
  mappings: MappingCheck[];
}

export interface SampleResponse {
  sampleId: string;
  sampleSize: number;
  total: number;
  method: 'dbid' | 'offset';
}

export interface SuggestionsRequest {
  /** The groups of one suggestion run, in list order. */
  set: Group[];
}

export interface SuggestionsResponse {
  mappings: WorkingMapping[];
}

export interface GroupsResponse {
  groups: Group[];
}

export interface AiGroupsRequest {
  connectionId: string;
  groups: Group[];
}

export interface AiGroupsResponse {
  available: boolean;
  reason?: AiReason;
  groups: Group[];
  dropped: { name: string; textKey: string }[];
  trimmed: boolean;
}

export interface ApiErrorBody {
  code: string;
  textKey: string;
  retryAfterSeconds?: number;
  openFlags?: number;
  flags?: { index: number; mappingId: string; code: string }[];
}

/** A mapping in an AI operation: no accepted flags, no status, no row 0. */
export interface AiMapping {
  id: string;
  targetContentType: string;
  source: Source;
  properties: PropertyRow[];
}

export type Operation =
  | { op: 'add'; mapping: AiMapping }
  | { op: 'update'; id: string; mapping: AiMapping }
  | { op: 'delete'; id: string }
  | { op: 'move'; id: string; toIndex: number };

export type AiReason =
  'not-configured' | 'unreachable' | 'timeout' | 'budget-exceeded' | 'schema-too-large' | 'invalid-output';

export interface AiTurn {
  role: 'user' | 'assistant';
  text: string;
}

export interface AiRequest {
  connectionId: string;
  revision: number;
  state: WorkingState;
  mappingRevs: Record<string, number>;
  flags: { mappingId: string; code: string; textKey: string; params: Record<string, string>; text: string }[];
  message?: string;
  history?: AiTurn[];
  /** Suggest only: the names of the groups of the request. */
  set?: string[];
  /** Suggest only: the ids of the rule cards of the run. */
  runMappingIds?: string[];
}

export interface AiResponse {
  available: boolean;
  reason?: AiReason;
  reply?: string;
  operations: Operation[];
  invalid: { operation: unknown; textKey: string }[];
  notSure: { mappingId?: string; signal: 'dropped-references' | 'name-only' | 'trimmed-schema' }[];
}
