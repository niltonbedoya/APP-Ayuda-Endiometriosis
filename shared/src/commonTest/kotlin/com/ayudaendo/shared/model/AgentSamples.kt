package com.ayudaendo.shared.model

/**
 * Wire samples shaped like what the edge gateway (`edge/src/agents/orchestrator.ts`) sends and accepts.
 * Common tests decode them; the JVM schema test validates the same strings against the exported JSON Schemas.
 */
object AgentSamples {
    private const val TAGS_LOW =
        """{"gluten":false,"dairy_casein":false,"histamine":"LOW","legumes_lectins":false,"fodmap":"MEDIUM"}"""
    private const val TAGS_HIGH =
        """{"gluten":true,"dairy_casein":true,"histamine":"HIGH","legumes_lectins":true,"fodmap":"HIGH"}"""

    /** Two days: day 1 with two tagged meals and batch cooking, day 2 disabled and empty. */
    const val PLAN: String =
        """{"days":[""" +
            """{"day_index":1,"enabled":true,"meals":[""" +
            """{"name":"Crema de calabaza","ingredients":[{"name":"Calabaza","quantity":0.5,"unit":"kg","category":"PRODUCE"}],""" +
            """"microbiota_tags":["fibra soluble"],"digestive_tags":$TAGS_LOW},""" +
            """{"name":"Salmón al horno","ingredients":[{"name":"Salmón","quantity":300,"unit":"g","category":"FISH"}],""" +
            """"microbiota_tags":[],"digestive_tags":$TAGS_HIGH}""" +
            """],"batch_cooking_flag":true},""" +
            """{"day_index":2,"enabled":false,"meals":[]}""" +
            """],"grocery_list":[""" +
            """{"item":"calabaza","display_name":"Calabaza","quantity":500,"unit":"g","category":"PRODUCE","checked":false,"sources":["Crema de calabaza"]},""" +
            """{"item":"salmon","display_name":"Salmón","quantity":300,"unit":"g","category":"FISH","checked":false,"sources":["Salmón al horno"]}""" +
            """],"seasonality_notes":["La calabaza está en temporada en otoño."]}"""

    const val WORKOUT: String =
        """{"modality":"RESTORATIVE","exercises":[{"exercise_id":"diaphragmatic_breathing","name":"Respiración diafragmática",""" +
            """"biomechanical_target":"Diafragma y suelo pélvico","sets":2,"reps_or_duration":"5 min",""" +
            """"video_ref":"diaphragmatic-breathing","safety_notes":"Para si notas dolor.","load_tags":[]}],""" +
            """"contraindicated_movements":["Abdominales tipo crunch"]}"""

    const val SUPPLEMENT: String =
        """{"compound":"Cúrcuma","biological_target":"Vías inflamatorias","evidence_level":"PRELIMINARY",""" +
            """"suggested_bioavailability_notes":"Se absorbe mejor con grasa.","warnings":["Consulta si tomas anticoagulantes."],""" +
            """"mandatory_disclaimer":"Información general, no es consejo médico."}"""

    const val SAFE: String =
        """{"status":"SAFE","alert_level":"INFO","emergency_reasons":[],"warning_reasons":[],""" +
            """"required_disclaimers":["GENERAL_NOT_MEDICAL_ADVICE"]}"""

    const val EMERGENCY_SAFETY: String =
        """{"status":"EMERGENCY_REDIRECT","alert_level":"CRITICAL","emergency_reasons":["FEVER"],"warning_reasons":[],""" +
            """"required_disclaimers":["GENERAL_NOT_MEDICAL_ADVICE"]}"""

    const val APPROVED_AUDIT: String =
        """{"status":"APPROVED","contract_violations":[],"safety_violations":[],"atomic_parity_verified":true}"""

    const val REJECTED_AUDIT: String =
        """{"status":"REJECTED_WITH_RETRY","contract_violations":["days[0].meals[0].name: must not be blank"],""" +
            """"safety_violations":[],"atomic_parity_verified":false}"""

    private const val SERVED = """"provider":"gemini","model":"gemini-3-flash""""

    const val EMERGENCY_RESPONSE: String =
        """{"outcome":"EMERGENCY_REDIRECT","request_type":"NUTRITION_PLAN","safety":$EMERGENCY_SAFETY,""" +
            """"notice":{"code":"EMERGENCY_REDIRECT","message":"Llama al 112 o acude a urgencias ahora."}}"""

    const val FALLBACK_PROVIDER_UNAVAILABLE: String =
        """{"outcome":"FALLBACK","request_type":"WORKOUT_PLAN","safety":$SAFE,""" +
            """"notice":{"code":"PROVIDER_UNAVAILABLE","message":"El servicio no está disponible ahora mismo."}}"""

    const val FALLBACK_INVALID_MODEL_OUTPUT: String =
        """{"outcome":"FALLBACK","request_type":"SUPPLEMENT_INFO","safety":$SAFE,""" +
            """"notice":{"code":"INVALID_MODEL_OUTPUT","message":"No hemos podido preparar tu recomendación."}}"""

    /** A replacement that cannot be completed carries the user's current plan unchanged. */
    const val FALLBACK_AUDIT_REJECTED: String =
        """{"outcome":"FALLBACK","request_type":"NUTRITION_REPLACE","safety":$SAFE,"result":$PLAN,"audit":$REJECTED_AUDIT,""" +
            """"notice":{"code":"AUDIT_REJECTED","message":"No hemos podido preparar una recomendación segura."},$SERVED}"""

    const val COMPLETED_NUTRITION_PLAN: String =
        """{"outcome":"COMPLETED","request_type":"NUTRITION_PLAN","safety":$SAFE,"result":$PLAN,"audit":$APPROVED_AUDIT,$SERVED}"""

    const val COMPLETED_NUTRITION_REPLACE: String =
        """{"outcome":"COMPLETED","request_type":"NUTRITION_REPLACE","safety":$SAFE,"result":$PLAN,"audit":$APPROVED_AUDIT,$SERVED}"""

    const val COMPLETED_WORKOUT: String =
        """{"outcome":"COMPLETED","request_type":"WORKOUT_PLAN","safety":$SAFE,"result":$WORKOUT,"audit":$APPROVED_AUDIT,$SERVED}"""

    const val COMPLETED_SUPPLEMENT: String =
        """{"outcome":"COMPLETED","request_type":"SUPPLEMENT_INFO","safety":$SAFE,"result":$SUPPLEMENT,"audit":$APPROVED_AUDIT,$SERVED}"""

    /** Every response sample, by name, so tests can cover each status the edge can return. */
    val RESPONSES: Map<String, String> = mapOf(
        "EMERGENCY_REDIRECT" to EMERGENCY_RESPONSE,
        "FALLBACK/PROVIDER_UNAVAILABLE" to FALLBACK_PROVIDER_UNAVAILABLE,
        "FALLBACK/INVALID_MODEL_OUTPUT" to FALLBACK_INVALID_MODEL_OUTPUT,
        "FALLBACK/AUDIT_REJECTED" to FALLBACK_AUDIT_REJECTED,
        "COMPLETED/NUTRITION_PLAN" to COMPLETED_NUTRITION_PLAN,
        "COMPLETED/NUTRITION_REPLACE" to COMPLETED_NUTRITION_REPLACE,
        "COMPLETED/WORKOUT_PLAN" to COMPLETED_WORKOUT,
        "COMPLETED/SUPPLEMENT_INFO" to COMPLETED_SUPPLEMENT,
    )
}
