import Ajv2020, { ErrorObject } from 'ajv/dist/2020';
import { findNodeAtLocation, Node, parseTree, ParseError, printParseErrorCode } from 'jsonc-parser';
import mappingSchema from '../../assets/schema/mapping.schema.json';
import workingSchema from '../../assets/schema/working-state.schema.json';
import { validGroupName } from '../model/group-names';
import { MappingFile } from '../model/mapping';

export interface JsonProblem {
  kind: 'syntax' | 'schema';
  line: number;
  column: number;
  message: string;
  /** A text key for a problem that the schema does not catch; the panel shows it instead of the message. */
  textKey?: string;
}

export type JsonCheck = { ok: true; value: MappingFile } | { ok: false; problem: JsonProblem };

const MAPPING_ID = 'https://guidedmapping.dev/schema/mapping.schema.json';

let validator: ReturnType<Ajv2020['getSchema']> | null = null;

function validate(value: unknown): ErrorObject[] {
  if (!validator) {
    const ajv = new Ajv2020({ allErrors: false, strict: false, validateFormats: false });
    ajv.addSchema(mappingSchema as object);
    ajv.addSchema(workingSchema as object);
    validator = ajv.getSchema(MAPPING_ID) ?? null;
  }
  if (!validator) {
    return [];
  }
  return validator(value) ? [] : (validator.errors ?? []);
}

/** 1-based line and column of an offset in the text. */
export function position(text: string, offset: number): { line: number; column: number } {
  const before = text.substring(0, offset);
  const lines = before.split('\n');
  return { line: lines.length, column: lines[lines.length - 1].length + 1 };
}

/** Parses the panel text (syntax first, then the export schema) and gives the first problem with its position. */
export function checkJson(text: string): JsonCheck {
  const errors: ParseError[] = [];
  const tree = parseTree(text, errors, { allowTrailingComma: false, disallowComments: true });
  if (errors.length > 0 || !tree) {
    const error = errors[0];
    const at = position(text, error ? error.offset : 0);
    return {
      ok: false,
      problem: { kind: 'syntax', ...at, message: error ? readable(printParseErrorCode(error.error)) : 'Empty text' },
    };
  }
  const value = nodeValue(tree);
  const schemaErrors = validate(value);
  if (schemaErrors.length > 0) {
    const error = schemaErrors[0];
    const path = error.instancePath
      .split('/')
      .slice(1)
      .map((part) => part.replace(/~1/g, '/').replace(/~0/g, '~'))
      .map((part) => (/^\d+$/.test(part) ? Number(part) : part));
    const node = findNodeAtLocation(tree, path) ?? tree;
    const at = position(text, node.offset);
    const where = error.instancePath === '' ? '' : `${error.instancePath}: `;
    return { ok: false, problem: { kind: 'schema', ...at, message: `${where}${error.message ?? 'invalid'}` } };
  }
  const file = value as MappingFile;
  const bad = file.mappings.findIndex((mapping) => !validGroupName(mapping.targetContentType));
  if (bad >= 0) {
    const node = findNodeAtLocation(tree, ['mappings', bad, 'targetContentType']) ?? tree;
    const at = position(text, node.offset);
    return { ok: false, problem: { kind: 'schema', ...at, message: '', textKey: 'json.nameInvalid' } };
  }
  return { ok: true, value: file };
}

function nodeValue(node: Node): unknown {
  switch (node.type) {
    case 'object': {
      const result: Record<string, unknown> = {};
      for (const property of node.children ?? []) {
        const [key, child] = property.children ?? [];
        if (key && child) {
          result[key.value as string] = nodeValue(child);
        }
      }
      return result;
    }
    case 'array':
      return (node.children ?? []).map(nodeValue);
    default:
      return node.value;
  }
}

/** {@code PropertyNameExpected} gives {@code Property name expected}. */
function readable(code: string): string {
  const words = code.replace(/([a-z])([A-Z])/g, '$1 $2').toLowerCase();
  return words.charAt(0).toUpperCase() + words.substring(1);
}
