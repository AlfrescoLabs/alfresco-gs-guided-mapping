import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { MappingStore } from './mapping-store';

/** Step 2 and 3 need a schema; without one the user goes back to step 1. */
export const hasSchemaGuard: CanActivateFn = () => {
  const store = inject(MappingStore);
  return store.schema() ? true : inject(Router).createUrlTree(['/connect']);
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
