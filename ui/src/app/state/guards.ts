import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { MappingStore } from './mapping-store';

/** Step 2 needs a schema and a ticked group or a mapping; else the user goes back to step 1. */
export const reviewGuard: CanActivateFn = () => {
  const store = inject(MappingStore);
  const ready = !!store.schema() && (store.groups().some((group) => group.ticked) || store.entries().length > 0);
  return ready ? true : inject(Router).createUrlTree(['/connect']);
};

/** Step 3 needs at least one mapping; without one the user goes to the last reachable step. */
export const hasMappingGuard: CanActivateFn = () => {
  const store = inject(MappingStore);
  const router = inject(Router);
  if (!store.schema()) {
    return router.createUrlTree(['/connect']);
  }
  return store.entries().length > 0 ? true : router.createUrlTree(['/review']);
};
