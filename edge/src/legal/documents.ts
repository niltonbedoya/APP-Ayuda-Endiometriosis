/**
 * The public legal texts (M6, R6): the privacy policy and the terms of use with the wellness disclaimer, in es-ES.
 * This file is their single source. The apps link to the pages built from it, and the WEL-6 test scans every string
 * here with the glossary, so the texts name no condition and use no diagnostic language.
 *
 * Every factual claim is checked against the code. Change the texts only together with the code they describe, and
 * bump the consent version in `shared/.../consent/ConsentRules.kt` (and here) when a change is material.
 *
 * Placeholders, replaced when the page is rendered (the rest of the text is HTML-escaped):
 * - `{responsable}`: the controller name (Worker var `LEGAL_CONTROLLER_NAME`);
 * - `{contacto}`: the contact address as a mailto link (Worker var `LEGAL_CONTACT_EMAIL`);
 * - `{privacidad}`, `{terminos}`: links to the other page;
 * - `{aepd}`: a link to the AEPD's website.
 */

/** The consent version these texts belong to; the apps store `ConsentRules.CURRENT_VERSION` = 5. */
export const LEGAL_VERSION = 'v5';
/** The date the v5 texts take effect: the date of the commit that wrote them. */
export const LEGAL_EFFECTIVE_DATE = '2026-11-29';
const MONTHS = ['enero', 'febrero', 'marzo', 'abril', 'mayo', 'junio', 'julio', 'agosto', 'septiembre', 'octubre', 'noviembre', 'diciembre'];
/** The effective date in words, derived from [LEGAL_EFFECTIVE_DATE] so the two can never disagree. */
export const LEGAL_EFFECTIVE_DATE_TEXT = ((iso: string): string => {
  const [year = 0, month = 1, day = 1] = iso.split('-').map(Number);
  return `${day} de ${MONTHS[month - 1]} de ${year}`;
})(LEGAL_EFFECTIVE_DATE);

/**
 * The page chrome: every user-facing string the renderer adds around the documents. It lives here, beside the
 * documents, so the WEL-6 scan of [legalTextEntries] covers it too.
 */
export const LEGAL_CHROME = {
  indexTitle: 'Textos legales',
  indexHeading: 'Textos legales de Marea',
  indexIdentity: 'Responsable: {responsable}. Contacto: {contacto}.',
  versionPrefix: 'Versión',
  effectiveFrom: 'en vigor desde el',
  privacyLink: 'política de privacidad',
  termsLink: 'términos de uso y aviso de bienestar',
} as const;

/** The fragment of the wellness disclaimer inside the terms; shared `ConsentDocument.WELLNESS_DISCLAIMER` links to it. */
export const WELLNESS_DISCLAIMER_ID = 'aviso-de-bienestar';

/** A paragraph, or a bulleted list. */
export type LegalBlock = string | { readonly list: readonly string[] };

export interface LegalSection {
  readonly heading: string;
  /** Fragment id, for a section the apps link to directly (`/legal/terminos#aviso-de-bienestar`). */
  readonly id?: string;
  readonly blocks: readonly LegalBlock[];
}

export interface LegalDocument {
  readonly path: '/legal/privacidad' | '/legal/terminos';
  readonly title: string;
  /** One line for the index page. */
  readonly summary: string;
  readonly sections: readonly LegalSection[];
}

export const PRIVACY_POLICY: LegalDocument = {
  path: '/legal/privacidad',
  title: 'Política de privacidad',
  summary: 'Qué datos usa Marea, dónde se guardan, qué se envía y cuáles son tus derechos.',
  sections: [
    {
      heading: 'Quién es responsable de tus datos',
      blocks: [
        'El responsable del tratamiento es {responsable}. Puedes escribirnos a {contacto} para cualquier pregunta sobre esta política o sobre tus datos.',
      ],
    },
    {
      heading: 'Para qué sirve Marea',
      blocks: [
        'Marea es una app de bienestar y hábitos. Te ayuda a registrar cómo estás cada día, a ver tus propios patrones a lo largo del ciclo y a adaptar menús de comida real y sesiones de movimiento suave a tu día. No es un producto sanitario y no valora ni interpreta lo que registras.',
        'Usamos tus datos solo para eso. No hay cuenta ni registro con correo o teléfono.',
      ],
    },
    {
      heading: 'Qué datos se guardan y dónde',
      blocks: [
        'Tus registros diarios (molestia física, energía, hinchazón, flujo menstrual y la nota del día), los datos de tu ciclo (inicio del último periodo, duración del ciclo y del periodo), tu menú, tus recordatorios personales y cuándo marcaste cada uno como hecho, las notas del día que escribes, la versión y la fecha de tu consentimiento y un identificador anónimo de instalación se guardan solo en tu teléfono.',
        'Los datos de tu ciclo y tus registros son datos relativos a la salud. Se guardan cifrados con SQLCipher, con una clave que solo existe en este dispositivo (Android Keystore o el llavero de iOS), y no se incluyen en las copias de seguridad. No tenemos ninguna copia en nuestro servidor.',
        'La hora del recordatorio diario, si lo activas, se guarda también en el teléfono.',
        'Los recordatorios personales que creas (el nombre que les pones, sus horas, sus días y su aviso) y su historial se guardan cifrados, igual que tus registros, y nunca se envían a nuestro servidor. Solo salen del teléfono si exportas su PDF y lo compartes tú.',
        'Las notas del día son textos libres que escribes tú para una fecha concreta, de hasta 500 caracteres. Se guardan cifradas, igual que tus registros, solo en tu teléfono; nunca se envían a nuestro servidor y no forman parte de «Exportar mis registros». Evita escribir en ellas datos de otras personas.',
        'Si lo deseas, puedes poner una foto tuya como avatar en la pantalla Ejercicios. La eliges con el selector de fotos del sistema, sin dar acceso a tu galería, y la app solo guarda una copia reducida en su almacenamiento privado de este teléfono. Esa foto nunca se envía a nuestro servidor, no se incluye en las copias de seguridad ni en «Exportar mis registros», y puedes quitarla cuando quieras con «Quitar foto».',
      ],
    },
    {
      heading: 'Qué se envía, cuándo y para qué',
      blocks: [
        'Solo cuando pides un menú, cambias un plato o personalizas tu sesión de movimiento, la app envía a nuestro servidor un resumen mínimo y sin tu nombre, únicamente para preparar ese menú o esa sesión:',
        {
          list: [
            'el tipo de petición (menú semanal, cambio de plato o sesión de movimiento);',
            'los valores de tu registro de hoy: molestia física (0 a 10), energía (1 a 5), hinchazón (0 a 3) y flujo menstrual; si hoy no has registrado nada, se envían valores neutros;',
            'la fase actual de tu ciclo y, para el menú semanal, las fases previstas para cada uno de sus 7 días;',
            'para el menú semanal, si quieres cocinar por lotes;',
            'al cambiar un plato, tu menú actual con su lista de la compra (incluidas las casillas que hayas marcado), el plato que quieres cambiar y el mensaje que escribas.',
          ],
        },
        'Nunca se envían tu nota del día, tu historial, las fechas de tu ciclo, tu nombre ni tus contactos. El servidor rechaza cualquier dato que no esté en esta lista. Te pedimos que no escribas datos personales en el mensaje para cambiar un plato.',
        'Para proteger el servicio frente a abusos, cada petición lleva también un identificador anónimo de instalación, generado al azar, y nuestro servidor ve la dirección IP de la conexión.',
      ],
    },
    {
      heading: 'Quién trata los datos que se envían',
      blocks: [
        {
          list: [
            'Nuestro servidor funciona en Cloudflare Workers (Cloudflare, Inc.), que actúa como encargado del tratamiento.',
            'Para preparar el menú o elegir los ejercicios de nuestro catálogo, el servidor pasa el resumen a un servicio externo de inteligencia artificial. Por defecto es Google Gemini (Google). Según la configuración del servicio puede ser otro proveedor (Anthropic, OpenAI u OpenRouter); en ese caso actualizaremos esta política.',
          ],
        },
        'Si el servicio de Gemini se usa en su modalidad gratuita, Google puede usar el contenido de las peticiones para mejorar sus productos. Por eso la app no envía ningún identificador tuyo a ese servicio: solo el resumen descrito.',
        'Estos proveedores pueden tratar los datos fuera del Espacio Económico Europeo. En ese caso, la transferencia se apoya en las garantías que ofrecen, como el Marco de Privacidad de Datos UE-EE. UU. o las cláusulas contractuales tipo de la Comisión Europea.',
      ],
    },
    {
      heading: 'Base jurídica',
      blocks: [
        'Tratamos tus datos con tu consentimiento explícito (artículo 9.2.a del RGPD, junto con su artículo 6.1.a), que das al aceptar esta política, los términos de uso y el aviso de bienestar al empezar a usar la app. Puedes retirarlo cuando quieras, sin que afecte a lo que se hizo antes.',
      ],
    },
    {
      heading: 'Cuánto tiempo se conservan',
      blocks: [
        {
          list: [
            'En tu teléfono, hasta que los borres con «Borrar todos mis datos» en Ajustes o desinstales la app.',
            'En nuestro servidor no hay ninguna base de datos de usuarias: el resumen se usa para responder a tu petición y no se guarda.',
            'Los límites de uso cuentan peticiones por identificador de instalación y por dirección IP en intervalos de 60 segundos. Estos contadores los mantiene Cloudflare y caducan solos.',
            'El identificador de instalación va dentro de un código firmado que se guarda solo en tu teléfono. El servidor no guarda ninguna lista de estos códigos, y cada uno caduca a los 30 días.',
            'Los registros técnicos del servidor anotan el tipo de petición, el resultado y el proveedor usado, nunca el contenido de lo que envías. Cloudflare los conserva unos pocos días para el funcionamiento del servicio.',
            'Lo que reciba el servicio de inteligencia artificial se rige además por las condiciones de su proveedor.',
          ],
        },
      ],
    },
    {
      heading: 'Tus derechos',
      blocks: [
        'Tus datos están en tu teléfono, así que puedes ejercer la mayoría de tus derechos directamente en la app:',
        {
          list: [
            'acceso y portabilidad: «Exportar mis registros» en Ajustes crea un PDF o un CSV con tus registros diarios;',
            'supresión: «Borrar todos mis datos» en Ajustes elimina de este teléfono tus registros, tu perfil, tu menú, tus recordatorios y su historial, tus notas del día y tu consentimiento, además de tu foto de avatar, al momento;',
            'retirada del consentimiento: borrar tus datos retira tu consentimiento, y desde entonces la app no envía nada.',
          ],
        },
        'Para cualquier otro derecho (rectificación, oposición o limitación) o cualquier duda, escríbenos a {contacto}. Como no guardamos tus datos en el servidor, no podemos verlos ni recuperarlos por ti.',
        'Si crees que no hemos tratado bien tus datos, puedes reclamar ante la Agencia Española de Protección de Datos ({aepd}).',
      ],
    },
    {
      heading: 'Edad mínima',
      blocks: ['Marea es para personas adultas. Debes tener al menos 18 años para usarla.'],
    },
    {
      heading: 'Sin publicidad ni seguimiento',
      blocks: [
        'Marea no muestra publicidad, no usa analítica ni herramientas de seguimiento y no vende ni cede tus datos. Estas páginas no usan cookies.',
      ],
    },
    {
      heading: 'Cambios en esta política',
      blocks: [
        'Si cambiamos algo importante, la app te pedirá que leas y aceptes de nuevo los textos antes de enviar nada. Puedes leer también los {terminos}.',
      ],
    },
  ],
};

export const TERMS_OF_USE: LegalDocument = {
  path: '/legal/terminos',
  title: 'Términos de uso y aviso de bienestar',
  summary: 'Qué es Marea y qué no es, cómo usarla y quién responde de qué.',
  sections: [
    {
      heading: 'Qué es Marea',
      blocks: [
        'Marea, ofrecida por {responsable}, es una app de bienestar y hábitos saludables. Te permite registrar cómo estás, ver tus propios patrones a lo largo del ciclo y recibir ideas de menús de comida real y de sesiones de movimiento suave.',
        'Al aceptar estos términos en la app confirmas que los has leído y que tienes al menos 18 años.',
      ],
    },
    {
      heading: 'Aviso de bienestar',
      id: WELLNESS_DISCLAIMER_ID,
      blocks: [
        'Marea ofrece información educativa y de hábitos saludables, sin finalidad médica ni diagnóstica. No es un producto sanitario, no valora ni interpreta lo que registras y no sustituye la consulta con un profesional sanitario.',
        'Los menús y las sesiones son sugerencias generales. Se preparan con un servicio de inteligencia artificial y se revisan con reglas automáticas, pero pueden contener errores. Revisa siempre los ingredientes según tus alergias e intolerancias, adapta el movimiento a cómo te sientes y para si algo no te sienta bien.',
        'Si algo te preocupa o notas algo muy distinto de lo habitual en ti, habla con un profesional sanitario. En la app tienes la página «Cuándo consultar», en la pantalla Hoy y en Ajustes, con orientación general y el teléfono 112. Funciona sin conexión.',
      ],
    },
    {
      heading: 'Uso de la app',
      blocks: [
        'Marea es para uso personal. Te pedimos que no intentes acceder al servicio de forma automatizada ni sobrecargarlo, y que no uses el campo de mensaje para enviar datos de otras personas.',
        'Podemos cambiar, limitar o dejar de ofrecer funciones que dependen de nuestro servidor. Las funciones que van en tu teléfono, como los registros y el calendario, siguen funcionando sin conexión.',
      ],
    },
    {
      heading: 'Responsabilidad',
      blocks: [
        'Ofrecemos Marea tal como es y con cuidado razonable, pero no podemos garantizar que funcione siempre sin interrupciones ni que todo su contenido sea exacto. Las decisiones sobre tu alimentación, tu actividad física y tu salud son tuyas.',
        'Nada de lo anterior limita la responsabilidad que la ley no permite limitar, ni tus derechos como persona consumidora.',
      ],
    },
    {
      heading: 'Privacidad',
      blocks: ['Cómo tratamos tus datos se explica en la {privacidad}, que forma parte de estos términos.'],
    },
    {
      heading: 'Cambios en estos términos',
      blocks: [
        'Si cambiamos algo importante, la app te pedirá que leas y aceptes de nuevo los textos antes de seguir enviando peticiones.',
      ],
    },
    {
      heading: 'Ley aplicable y contacto',
      blocks: [
        'Estos términos se rigen por la legislación española. Si eres persona consumidora, puedes acudir a los tribunales de tu domicilio.',
        'Para cualquier pregunta, escríbenos a {contacto}.',
      ],
    },
  ],
};

/** In the order of the index page. */
export const LEGAL_DOCUMENTS: readonly LegalDocument[] = [PRIVACY_POLICY, TERMS_OF_USE];

/** Every user-facing string of the legal texts, keyed by where it is, for the WEL-6 scan. */
export function legalTextEntries(): LegalTextEntry[] {
  const chrome = Object.entries(LEGAL_CHROME).map(([key, text]): LegalTextEntry => [`chrome.${key}`, text]);
  return chrome.concat(LEGAL_DOCUMENTS.flatMap((doc): LegalTextEntry[] => [
    [`${doc.path}.title`, doc.title],
    [`${doc.path}.summary`, doc.summary],
    ...doc.sections.flatMap((section, s): LegalTextEntry[] => [
      [`${doc.path}.sections[${s}].heading`, section.heading],
      ...section.blocks.flatMap((block, b): LegalTextEntry[] =>
        typeof block === 'string'
          ? [[`${doc.path}.sections[${s}].blocks[${b}]`, block]]
          : block.list.map((item, i): LegalTextEntry => [`${doc.path}.sections[${s}].blocks[${b}][${i}]`, item]),
      ),
    ]),
  ]));
}

export type LegalTextEntry = readonly [source: string, text: string];
