import { TargetType } from './api';
import { PropertyRow } from './mapping';
import { normaliseName } from './name-normaliser';

/** Row 0 of a mapping, built like ContentTypeRow.java: explicit link, else name match (first QName), else the target name. */
export function contentTypeRow(target: TargetType, repositoryTypes: string[]): PropertyRow {
  return {
    sourceProperty: sourceProperty(target, repositoryTypes),
    targetProperty: 'contentType',
    dataType: 'string',
    generated: true,
  };
}

function sourceProperty(target: TargetType, repositoryTypes: string[]): string {
  if (target.repositoryTypes.length > 0) {
    return target.repositoryTypes[0];
  }
  const names = [target.name, ...target.synonyms].map(normaliseName);
  const linked = [...repositoryTypes].sort().find((qname) => names.includes(normaliseName(qname)));
  return linked ?? target.name;
}
