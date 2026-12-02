import { Flag, RepositorySchema } from '../model/api';
import { propertyTitle } from '../model/sources';

/** A button of a flag on step 3. */
export interface FlagButton {
  action: string;
  textKey: string;
  params: Record<string, string>;
}

/** The buttons of a flag, with their labels. */
export function flagButtons(flag: Flag, schema: RepositorySchema | null): FlagButton[] {
  return flag.actions.map((action): FlagButton => {
    switch (action) {
      case 'accept':
        return { action, textKey: 'action.accept', params: {} };
      case 'accept-anyway':
        return { action, textKey: 'action.acceptAnyway', params: {} };
      case 'remove-property':
        return {
          action,
          textKey: 'action.removeProperty',
          params: { property: flag.params['property'] ?? propertyTitle(flag.target?.value ?? '', schema) },
        };
      case 'remove-row':
        return { action, textKey: 'action.removeRow', params: {} };
      case 'remove-reference':
        return flag.target?.kind === 'id'
          ? { action, textKey: 'action.newId', params: {} }
          : { action, textKey: 'action.removeReference', params: {} };
      case 'delete-mapping':
        return { action, textKey: 'action.deleteMapping', params: {} };
      default:
        return { action, textKey: action, params: {} };
    }
  });
}

/** What a flag action does to the store; "toDraft" goes back to step 2 with a draft card. */
export type ActionEffect =
  | { kind: 'accept' }
  | { kind: 'acceptFlag' }
  | { kind: 'removeProperty'; property: string }
  | { kind: 'removeRow'; targetProperty: string }
  | { kind: 'toDraft'; clear: 'source' | 'target' }
  | { kind: 'newId' }
  | { kind: 'delete' }
  | { kind: 'none' };

export function actionEffect(action: string, flag: Flag): ActionEffect {
  switch (action) {
    case 'accept':
      return { kind: 'accept' };
    case 'accept-anyway':
      return { kind: 'acceptFlag' };
    case 'remove-property':
      return { kind: 'removeProperty', property: flag.target?.value ?? '' };
    case 'remove-row':
      return { kind: 'removeRow', targetProperty: flag.params['targetProperty'] ?? flag.target?.value ?? '' };
    case 'remove-reference':
      switch (flag.target?.kind) {
        case 'property':
          return { kind: 'removeProperty', property: flag.target.value };
        case 'source':
          return { kind: 'toDraft', clear: 'source' };
        case 'target':
          return { kind: 'toDraft', clear: 'target' };
        case 'id':
          return { kind: 'newId' };
        default:
          return { kind: 'none' };
      }
    case 'delete-mapping':
      return { kind: 'delete' };
    default:
      return { kind: 'none' };
  }
}
