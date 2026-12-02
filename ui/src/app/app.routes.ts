import { Routes } from '@angular/router';
import { ConnectStepComponent } from './connect/connect-step.component';
import { ExportStepComponent } from './export/export-step.component';
import { ReviewStepComponent } from './review/review-step.component';
import { hasMappingGuard, hasSchemaGuard } from './state/guards';

export const routes: Routes = [
  { path: 'connect', component: ConnectStepComponent },
  { path: 'review', component: ReviewStepComponent, canActivate: [hasSchemaGuard] },
  { path: 'export', component: ExportStepComponent, canActivate: [hasMappingGuard] },
  { path: '', pathMatch: 'full', redirectTo: 'connect' },
  { path: '**', redirectTo: 'connect' },
];
