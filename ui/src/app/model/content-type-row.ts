import { findGroup } from './group-names';
import { Group, PropertyRow, Source } from './mapping';

/**
 * The repository type of a mapping, as ContentTypeRow.java: the type of its type source, else the
 * repository type of its group.
 */
export function repositoryTypeOf(targetContentType: string, source: Source, groups: Group[]): string | undefined {
  if (source.type === 'contentType') {
    return source.contentType;
  }
  return findGroup(groups, targetContentType)?.repositoryType;
}

/** Row 0 of a mapping: the repository type of the mapping, else the target content type name. */
export function contentTypeRow(targetContentType: string, source: Source, groups: Group[]): PropertyRow {
  return {
    sourceProperty: repositoryTypeOf(targetContentType, source, groups) ?? targetContentType,
    targetProperty: 'contentType',
    dataType: 'string',
    generated: true,
  };
}
