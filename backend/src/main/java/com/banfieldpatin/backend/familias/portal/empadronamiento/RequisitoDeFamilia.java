package com.banfieldpatin.backend.familias.portal.empadronamiento;

import com.banfieldpatin.backend.empadronamiento.checklist.CodigoRequisitoFederativo;
import com.banfieldpatin.backend.empadronamiento.checklist.EstadoRequisitoFederativo;

/**
 * Un requisito del checklist federativo para la FAMILIA: solo el código y el estado. No lleva el detalle del club (campos
 * faltantes, avisos de configuración, motivos de observación de ADMIN): la pantalla explica cada requisito con textos fijos.
 */
public record RequisitoDeFamilia(CodigoRequisitoFederativo codigo, EstadoRequisitoFederativo estado) {
}
