import { ApplicationConfig, inject, provideAppInitializer, provideZoneChangeDetection } from '@angular/core';
import { HttpClient, provideHttpClient, withXsrfConfiguration } from '@angular/common/http';
import { provideRouter } from '@angular/router';
import { provideAnimations } from '@angular/platform-browser/animations';
import { provideAppConfig, provideI18N, TranslationService } from '@alfresco/adf-core';
import { TranslateService } from '@ngx-translate/core';
import { firstValueFrom } from 'rxjs';
import { routes } from './app.routes';
import { ConfigResponse } from './model/api';
import { MappingStore } from './state/mapping-store';

export const appConfig: ApplicationConfig = {
  providers: [
    provideZoneChangeDetection({ eventCoalescing: true }),
    provideRouter(routes),
    provideAnimations(),
    provideHttpClient(withXsrfConfiguration({ cookieName: 'XSRF-TOKEN', headerName: 'X-XSRF-TOKEN' })),
    provideAppConfig(),
    // ADF configures ngx-translate; its loader also loads the tool's own texts from assets/i18n/en.json.
    provideI18N({
      defaultLanguage: 'en',
      assets: [
        ['adf-core', 'assets/adf-core'],
        ['guided-mapping', 'assets'],
      ],
    }),
    // ADF registers the translation folders when its TranslationService is created; then the
    // language is chosen, which loads assets/adf-core/i18n/en.json and assets/i18n/en.json.
    provideAppInitializer(() => {
      inject(TranslationService);
      return firstValueFrom(inject(TranslateService).use('en')).then(() => undefined);
    }),
    // Calls GET /api/config first, which also sets the CSRF cookie. A failure must not block the UI.
    provideAppInitializer(() => {
      const http = inject(HttpClient);
      const store = inject(MappingStore);
      return firstValueFrom(http.get<ConfigResponse>('/api/config')).then(
        (config) => store.config.set(config),
        () => undefined,
      );
    }),
  ],
};
