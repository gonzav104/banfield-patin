package com.banfieldpatin.backend.inicio;

import java.util.UUID;

public record AptoPendiente(UUID deportistaId, String nombre, String apellido, String estado) {
}
