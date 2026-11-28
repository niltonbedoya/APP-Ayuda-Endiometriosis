# Source directive (verbatim)

The product owner's directive of 2026-11-28, as pasted, in two parts. It is kept verbatim as the source of the specs. Where the change deviates from it, [`proposal.md`](proposal.md) says why, with evidence.

---

# DIRECTRIZ DE REESTRUCTURACIÓN DE ARQUITECTURA Y CUMPLIMIENTO (STORE-READY / NON-MEDICAL)

## 1. CONTEXTO Y OBJETIVO REGULATORIO
Esta aplicación se publicará de forma externa en **Apple App Store y Google Play** (ámbito España / Unión Europea). 

Para evitar que el software sea clasificado como **Producto Sanitario (SaMD bajo el Reglamento Europeo MDR 2017/745)**, evitar bloqueos en la revisión de las tiendas y **no requerir avales/firmas de médicos ni auditorías sanitarias complejas**, debemos eliminar cualquier rasgo clínico y posicionar la app estrictamente en la categoría de **Bienestar, Hábitos Saludables y Seguimiento del Ciclo (Health & Fitness / Wellness)**.

El cumplimiento legal se limitará a una **Política de Privacidad (RGPD)** y unos **Términos de Uso + Descargo de Responsabilidad (Disclaimer)** estándar para apps de bienestar.

---

## 2. ELEMENTOS QUE DEBEMOS ELIMINAR O SUSTITUIR (BLOQUEANTES)

1. **Eliminar referencia a patologías concretas:**
   - Eliminar el término **"Endometriosis"** (y cualquier mención a "patologías asociadas" o diagnósticos) del nombre del proyecto, metadatos, textos de interfaz, prompts de sistema y esquemas internos.
   - **Nuevo enfoque:** Asistente adaptativo de bienestar cíclico, energía vital, nutrición antiinflamatoria y movilidad consciente.

2. **Eliminar el agente `triaje` y el *Red Flag Circuit Breaker*:**
   - No debemos evaluar síntomas graves (dolor 10/10, fiebre, síncope, signos peritoneales, sangrado anormal) ni emitir estados de emergencia (`EMERGENCY_REDIRECT` / `SAFE`), ya que realizar triaje clínico convierte la app en un producto sanitario regulado.
   - **Sustitución:** Implementar un **banner o aviso informativo estático** en la UI (y en los metadatos de respuesta del `auditor`) recordando que la app es una herramienta de estilo de vida y bienestar que no evalúa síntomas ni sustituye la consulta profesional.

3. **Eliminar el servidor MCP de OCR médico (`mcp-ocr-medical`):**
   - Eliminar cualquier funcionalidad de escaneo, lectura o extracción de datos de informes médicos o analíticas clínicas. Esto evita el tratamiento de historiales clínicos complejos y las restricciones de las tiendas sobre lectura de documentación médica.

4. **Eliminar el agente `fitoterapista` y cruces con medicación:**
   - Eliminar el catálogo de suplementación/fitoquímica (NAC, cúrcuma, bisglicinato de magnesio, etc.) y cualquier lógica que cruce compuestos con embarazo, lactancia o fármacos (ej. anticoagulantes), ya que se considera asesoramiento farmacológico/clínico.
   - **Sustitución:** Integrar las recomendaciones nutricionales exclusivamente a través de **alimentos reales y recetas** dentro del agente `planificador`.

---

## 3. NÚCLEO DE VALOR QUE SE CONSERVA (100 % VÁLIDO PARA TIENDAS)

1. **Check-in Diario y Calendario Semafórico (*Pattern Heatmap*):**
   - Registro rápido de bienestar general, nivel de energía (1–5), nivel de confort/molestia física y fase del ciclo, representado visualmente mediante el semáforo (Verde / Amarillo / Rojo).
2. **Planificador Nutricional Semanal + Lista de la Compra Atómica (HITL):**
   - Generación conversacional de menús de 7 días adaptados a la fase del ciclo, modo *batch cooking*, etiquetas informativas de tolerancia digestiva (gluten, lácteos, histamina, FODMAPs, lectinas) y sincronización atómica de ingredientes en la lista de la compra.
3. **Entrenamiento Bimodal (Movilidad Suave vs. Fuerza):**
   - Adaptación de rutinas físicas según el estado del semáforo y energía del día (movilidad, estiramientos y relajación en días rojos; fuerza progresiva en días verdes/amarillos).
4

## 4. REFACTORIZACIÓN DE AGENTES Y CONTRATOS ZOD

Actualiza la arquitectura multiagente y los esquemas de TypeScript/Zod con nomenclatura neutra de bienestar (sin vocabulario médico):

- **`orquestador`:** Mantiene la coordinación de sesión, memoria Engram™ y enrutamiento directo al pipeline de bienestar (sin paso previo por triaje clínico).
- **`analizador`:** Evalúa `WellnessState` (fase del ciclo, estado del semáforo `RED | YELLOW | GREEN` y previsión de días de menor energía `projected_low_energy_window`, eliminando `clinical_risk` y `confidence_score` diagnóstico).
- **`planificador`:** Se mantiene intacto (`WeeklyNutritionPlan` + lista de la compra atómica + etiquetas digestivas).
- **`entrenador_personal`:** Renombrar el contrato `WorkoutPrescription` a **`WorkoutPlan`** (eliminar `contraindicated_movements` con enfoque clínico y usar `intensity_guidelines` o `movement_notes`).
- **`auditor` (QA & Compliance Gatekeeper):** Validar que ninguna respuesta generada por el LLM mencione enfermedades, recomiende suplementos/fármacos, realice diagnósticos o sugiera ejercicios de alta intensidad en días de semáforo rojo, asegurando además la paridad atómica entre menú y lista de la compra.

---

## 5. REQUISITOS LEGALES MÍNIMOS PARA PUBLICACIÓN (A PREPARAR EN PARALELO)
Para publicar en App Store y Google Play bajo este modelo sin médicos ni trámites sanitarios, el proyecto solo requerirá alojar en una URL pública:
1. **Política de Privacidad (RGPD):** Declarando que todos los registros de ciclo y bienestar permanecen almacenados y cifrados localmente en el dispositivo del usuario (*Local-First*) y que solo se envían consultas anonimizadas al modelo de lenguaje para generar recetas y rutinas.
2. **Términos de Uso y Descargo de Responsabilidad (*Wellness Disclaimer*):** Aceptación explícita en el *onboarding* de que la aplicación ofrece información educativa y de hábitos saludables, sin finalidad médica ni diagnóstica.

---

## TAREA INMEDIATA PARA TI (ASISTENTE DE PROGRAMACIÓN)
Con base en estas directrices:
1. Actualiza el `README.md` y las especificaciones en `openspec/` y `docs/`.
2. Propón la nueva estructura de carpetas, agentes y contratos Zod refactorizados (sin `triaje`, `fitoterapista` ni `mcp-ocr-medical`).
3. Define el nuevo plan de hitos TDD adaptado a esta arquitectura limpia de bienestar.
