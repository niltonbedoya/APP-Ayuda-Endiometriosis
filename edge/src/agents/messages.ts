import type { NoticeCode } from '../core/contracts/index.ts';

/**
 * The only user-facing copy the edge produces (es-ES). The apps may render their own localized strings
 * from `notice.code`; these texts are the safe default.
 */
export const NOTICE_MESSAGES: Readonly<Record<NoticeCode, string>> = {
  EMERGENCY_REDIRECT:
    'Lo que nos cuentas puede necesitar atención médica urgente. Llama al 112 o acude a urgencias ahora. Esta app no puede valorar una urgencia.',
  AUDIT_REJECTED:
    'No hemos podido preparar una recomendación que cumpla nuestras normas de seguridad. Inténtalo de nuevo más tarde.',
  INVALID_MODEL_OUTPUT: 'No hemos podido preparar tu recomendación en este momento. Inténtalo de nuevo más tarde.',
  PROVIDER_UNAVAILABLE:
    'El servicio de recomendaciones no está disponible ahora mismo. Inténtalo de nuevo en unos minutos.',
};
