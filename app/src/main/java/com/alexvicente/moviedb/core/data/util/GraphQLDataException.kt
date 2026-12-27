package com.alexvicente.moviedb.core.data.util

/**
 * Se lanza cuando el servidor GraphQL responde sin errores de red/transporte, pero sin datos utilizables:
 * o reportó errores (response.errors), o la respuesta llegó vacía.
 *
 * El mensaje es técnico: ErrorMapper le muestra otro al usuario.
 */

class GraphQLDataException(message: String): Exception(message)