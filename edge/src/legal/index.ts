export {
  LEGAL_DOCUMENTS,
  LEGAL_EFFECTIVE_DATE,
  LEGAL_EFFECTIVE_DATE_TEXT,
  LEGAL_VERSION,
  type LegalBlock,
  type LegalDocument,
  type LegalSection,
  legalTextEntries,
  PRIVACY_POLICY,
  TERMS_OF_USE,
  WELLNESS_DISCLAIMER_ID,
} from './documents.ts';
export { escapeHtml, LEGAL_STYLE, type LegalIdentity, legalStyleHash, renderLegalDocument, renderLegalIndex } from './render.ts';
export { isLegalPath, legalIdentity, legalPage } from './routes.ts';
