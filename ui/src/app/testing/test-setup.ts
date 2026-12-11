import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { EnvironmentProviders, Provider } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { provideRouter, Routes } from '@angular/router';
import { provideTranslateService, TranslateService } from '@ngx-translate/core';
import en from '../../assets/i18n/en.json';
import { ConfigResponse, RepositorySchema } from '../model/api';
import { Group } from '../model/mapping';

export const CONFIG: ConfigResponse = {
  namingTable: [
    { signal: 'Location', hint: 'where an item lives', values: { alfresco: 'Folder', nuxeo: 'Workspace and folder' } },
  ],
  connectors: [{ id: 'alfresco', namingColumn: 'alfresco' }],
  ai: { available: false, reason: 'not-configured', provider: '', model: '' },
  limits: {
    maxFolders: 2000,
    maxFolderDepth: 3,
    maxTags: 1000,
    maxCategoryNodes: 1000,
    maxCategoryDepth: 5,
    pageSize: 100,
  },
};

export const EMPTY_SCHEMA: RepositorySchema = {
  locations: [],
  types: [],
  aspects: [],
  properties: [],
  tags: [],
  categories: [],
  caps: [],
  approximateTotals: false,
};

/** Common providers: router, real English texts, HTTP testing backend, no animations. */
export function baseProviders(routes: Routes = []): (Provider | EnvironmentProviders)[] {
  return [
    provideRouter(routes),
    provideTranslateService(),
    provideHttpClient(),
    provideHttpClientTesting(),
    provideNoopAnimations(),
  ];
}

export function useEnglish(): void {
  const translate = TestBed.inject(TranslateService);
  translate.setTranslation('en', en);
  translate.use('en');
}

export const SEED_SCHEMA: RepositorySchema = {
  locations: [
    { nodeId: 'n1', path: '/Sites/legal/documentLibrary/Contracts', display: 'legal / Contracts', depth: 1 },
    { nodeId: 'n2', path: '/Sites/finance/documentLibrary/Invoices', display: 'finance / Invoices', depth: 1 },
  ],
  types: [
    {
      qname: 'acme:contract',
      title: 'Contract',
      parent: 'cm:content',
      mandatoryAspects: ['acme:regional'],
      properties: ['acme:contractType'],
    },
    {
      qname: 'acme:invoice',
      title: 'Invoice',
      parent: 'cm:content',
      mandatoryAspects: ['acme:regional'],
      properties: ['acme:vendor'],
    },
  ],
  aspects: [{ qname: 'acme:regional', title: 'Regional', properties: ['acme:country'] }],
  properties: [
    {
      qname: 'cm:created',
      title: 'Created Date',
      dataType: 'datetime',
      repositoryType: 'd:datetime',
      owner: { kind: 'COMMON' },
      tokenised: 'false',
    },
    {
      qname: 'acme:contractType',
      title: 'Contract type',
      dataType: 'string',
      repositoryType: 'd:text',
      owner: { kind: 'TYPE', qname: 'acme:contract' },
      tokenised: 'true',
    },
    {
      qname: 'acme:vendor',
      title: 'Vendor',
      dataType: 'string',
      repositoryType: 'd:text',
      owner: { kind: 'TYPE', qname: 'acme:invoice' },
      tokenised: 'true',
    },
    {
      qname: 'acme:country',
      title: 'Country',
      dataType: 'string',
      repositoryType: 'd:text',
      owner: { kind: 'ASPECT', qname: 'acme:regional' },
      tokenised: 'false',
    },
  ],
  tags: [{ id: 't1', name: 'signed' }],
  categories: [{ id: 'c1', path: 'HR/Personnel', parentId: null }],
  caps: [],
  approximateTotals: false,
};

export const SEED_CONFIG: ConfigResponse = { ...CONFIG };

/** Ticked groups of the main flow: Contract and Invoice with their repository types, and HR document. */
export const SEED_GROUPS: Group[] = [
  {
    name: 'Contract',
    origin: 'rules',
    ticked: true,
    sources: [],
    repositoryType: 'acme:contract',
    suggestionsDone: false,
  },
  {
    name: 'Invoice',
    origin: 'rules',
    ticked: true,
    sources: [],
    repositoryType: 'acme:invoice',
    suggestionsDone: false,
  },
  { name: 'HR document', origin: 'user', ticked: true, sources: [], suggestionsDone: false },
];
