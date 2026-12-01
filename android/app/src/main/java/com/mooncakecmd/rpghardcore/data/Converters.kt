package com.mooncakecmd.rpghardcore.data

import androidx.room.TypeConverter
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true }

/** Colunas compostas (lista de atributos, mapa de feitoEm) guardadas como JSON em TEXT -- o
 * próprio Room não tem um tipo nativo pra List/Map, e o volume de dados aqui (poucas entradas por
 * missão) não justifica uma tabela relacional separada. */
class Converters {
    @TypeConverter
    fun atributosParaTexto(valor: List<String>): String = json.encodeToString(valor)

    @TypeConverter
    fun textoParaAtributos(texto: String): List<String> =
        if (texto.isBlank()) emptyList() else json.decodeFromString(texto)

    @TypeConverter
    fun feitoEmParaTexto(valor: Map<String, FeitoEmEntryLocal>): String = json.encodeToString(valor)

    @TypeConverter
    fun textoParaFeitoEm(texto: String): Map<String, FeitoEmEntryLocal> =
        if (texto.isBlank()) emptyMap() else json.decodeFromString(texto)
}
