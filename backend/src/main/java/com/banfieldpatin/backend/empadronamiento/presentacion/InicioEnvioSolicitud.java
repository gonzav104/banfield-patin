package com.banfieldpatin.backend.empadronamiento.presentacion;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** ADMIN revisó el paquete con esta huella y va a enviarlo; la observación resuelve los casos señalados. */
public record InicioEnvioSolicitud(@NotBlank @Size(max = 64) String huella, @Size(max = 500) String observacion) {
}
