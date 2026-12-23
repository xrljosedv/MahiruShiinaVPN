package com.xrljosedv.mahirushiinavpn.data

object WorldCountries {
    val streamingZeroAdsCodes = setOf("AL", "MD", "MM", "RU", "BS", "AD", "MC", "LI", "MN", "GE")

    val all: List<CountryInfo> = listOf(
        CountryInfo("US", "Estados Unidos", "América", "🇺🇸"),
        CountryInfo("JP", "Japón", "Asia", "🇯🇵"),
        CountryInfo("SG", "Singapur", "Asia", "🇸🇬"),
        CountryInfo("DE", "Alemania", "Europa", "🇩🇪"),
        CountryInfo("GB", "Reino Unido", "Europa", "🇬🇧"),
        CountryInfo("NL", "Países Bajos", "Europa", "🇳🇱"),
        CountryInfo("CA", "Canadá", "América", "🇨🇦"),
        CountryInfo("FR", "Francia", "Europa", "🇫🇷"),
        CountryInfo("BR", "Brasil", "América", "🇧🇷"),
        CountryInfo("MX", "México", "América", "🇲🇽"),
        CountryInfo("HK", "Hong Kong", "Asia", "🇭🇰"),
        CountryInfo("NO", "Noruega", "Europa", "🇳🇴"),
        CountryInfo("AL", "Albania", "Europa", "🇦🇱", true),
        CountryInfo("MD", "Moldavia", "Europa", "🇲🇩", true),
        CountryInfo("MM", "Myanmar", "Asia", "🇲🇲", true),
        CountryInfo("PE", "Perú", "América", "🇵🇪"),
        CountryInfo("AR", "Argentina", "América", "🇦🇷"),
        CountryInfo("CL", "Chile", "América", "🇨🇱"),
        CountryInfo("CO", "Colombia", "América", "🇨🇴"),
        CountryInfo("ES", "España", "Europa", "🇪🇸"),
        CountryInfo("IT", "Italia", "Europa", "🇮🇹"),
        CountryInfo("PL", "Polonia", "Europa", "🇵🇱"),
        CountryInfo("SE", "Suecia", "Europa", "🇸🇪"),
        CountryInfo("CH", "Suiza", "Europa", "🇨🇭"),
        CountryInfo("FI", "Finlandia", "Europa", "🇫🇮"),
        CountryInfo("KR", "Corea del Sur", "Asia", "🇰🇷"),
        CountryInfo("TW", "Taiwán", "Asia", "🇹🇼"),
        CountryInfo("IN", "India", "Asia", "🇮🇳"),
        CountryInfo("ID", "Indonesia", "Asia", "🇮🇩"),
        CountryInfo("TH", "Tailandia", "Asia", "🇹🇭"),
        CountryInfo("VN", "Vietnam", "Asia", "🇻🇳"),
        CountryInfo("MY", "Malasia", "Asia", "🇲🇾"),
        CountryInfo("PH", "Filipinas", "Asia", "🇵🇭"),
        CountryInfo("AU", "Australia", "Oceanía", "🇦🇺"),
        CountryInfo("NZ", "Nueva Zelanda", "Oceanía", "🇳🇿"),
        CountryInfo("TR", "Turquía", "Europa/Asia", "🇹🇷"),
        CountryInfo("RU", "Rusia", "Europa/Asia", "🇷🇺", true),
        CountryInfo("UA", "Ucrania", "Europa", "🇺🇦"),
        CountryInfo("RO", "Rumania", "Europa", "🇷🇴"),
        CountryInfo("BG", "Bulgaria", "Europa", "🇧🇬"),
        CountryInfo("CZ", "República Checa", "Europa", "🇨🇿"),
        CountryInfo("AT", "Austria", "Europa", "🇦🇹"),
        CountryInfo("BE", "Bélgica", "Europa", "🇧🇪"),
        CountryInfo("DK", "Dinamarca", "Europa", "🇩🇰"),
        CountryInfo("IE", "Irlanda", "Europa", "🇮🇪"),
        CountryInfo("PT", "Portugal", "Europa", "🇵🇹"),
        CountryInfo("GR", "Grecia", "Europa", "🇬🇷"),
        CountryInfo("HU", "Hungría", "Europa", "🇭🇺"),
        CountryInfo("SK", "Eslovaquia", "Europa", "🇸🇰"),
        CountryInfo("RS", "Serbia", "Europa", "🇷🇸"),
        CountryInfo("HR", "Croacia", "Europa", "🇭🇷"),
        CountryInfo("LT", "Lituania", "Europa", "🇱🇹"),
        CountryInfo("LV", "Letonia", "Europa", "🇱🇻"),
        CountryInfo("EE", "Estonia", "Europa", "🇪🇪"),
        CountryInfo("ZA", "Sudáfrica", "África", "🇿🇦"),
        CountryInfo("EG", "Egipto", "África", "🇪🇬"),
        CountryInfo("KE", "Kenia", "África", "🇰🇪"),
        CountryInfo("NG", "Nigeria", "África", "🇳🇬"),
        CountryInfo("MA", "Marruecos", "África", "🇲🇦"),
        CountryInfo("AE", "Emiratos Árabes", "Asia", "🇦🇪"),
        CountryInfo("SA", "Arabia Saudita", "Asia", "🇸🇦"),
        CountryInfo("IL", "Israel", "Asia", "🇮🇱"),
        CountryInfo("PK", "Pakistán", "Asia", "🇵🇰"),
        CountryInfo("BD", "Bangladés", "Asia", "🇧🇩"),
        CountryInfo("CN", "China", "Asia", "🇨🇳"),
        CountryInfo("KZ", "Kazajistán", "Asia", "🇰🇿"),
        CountryInfo("EC", "Ecuador", "América", "🇪🇨"),
        CountryInfo("BO", "Bolivia", "América", "🇧🇴"),
        CountryInfo("PY", "Paraguay", "América", "🇵🇾"),
        CountryInfo("UY", "Uruguay", "América", "🇺🇾"),
        CountryInfo("VE", "Venezuela", "América", "🇻🇪"),
        CountryInfo("PA", "Panamá", "América", "🇵🇦"),
        CountryInfo("CR", "Costa Rica", "América", "🇨🇷"),
        CountryInfo("DO", "República Dominicana", "América", "🇩🇴"),
        CountryInfo("GT", "Guatemala", "América", "🇬🇹"),
        CountryInfo("HN", "Honduras", "América", "🇭🇳"),
        CountryInfo("SV", "El Salvador", "América", "🇸🇻"),
        CountryInfo("NI", "Nicaragua", "América", "🇳🇮"),
        CountryInfo("PR", "Puerto Rico", "América", "🇵🇷"),
        CountryInfo("CU", "Cuba", "América", "🇨🇺"),
        CountryInfo("HT", "Haití", "América", "🇭🇹"),
        CountryInfo("TT", "Trinidad y Tobago", "América", "🇹🇹"),
        CountryInfo("BB", "Barbados", "América", "🇧🇧"),
        CountryInfo("BS", "Bahamas", "América", "🇧🇸", true),
        CountryInfo("BZ", "Belice", "América", "🇧🇿"),
        CountryInfo("GY", "Guyana", "América", "🇬🇾"),
        CountryInfo("SR", "Surinam", "América", "🇸🇷"),
        CountryInfo("MO", "Macao", "Asia", "🇲🇴"),
        CountryInfo("MK", "Macedonia del Norte", "Europa", "🇲🇰"),
        CountryInfo("MG", "Madagascar", "África", "🇲🇬"),
        CountryInfo("MW", "Malaui", "África", "🇲🇼"),
        CountryInfo("AD", "Andorra", "Europa", "🇦🇩", true),
        CountryInfo("AF", "Afganistán", "Asia", "🇦🇫"),
        CountryInfo("AM", "Armenia", "Asia", "🇦🇲"),
        CountryInfo("AO", "Angola", "África", "🇦🇴"),
        CountryInfo("AZ", "Azerbaiyán", "Asia", "🇦🇿"),
        CountryInfo("BA", "Bosnia y Herzegovina", "Europa", "🇧🇦"),
        CountryInfo("BF", "Burkina Faso", "África", "🇧🇫"),
        CountryInfo("BH", "Baréin", "Asia", "🇧🇭"),
        CountryInfo("BI", "Burundi", "África", "🇧🇮"),
        CountryInfo("BJ", "Benín", "África", "🇧🇯"),
        CountryInfo("BN", "Brunéi", "Asia", "🇧🇳"),
        CountryInfo("BT", "Bután", "Asia", "🇧🇹"),
        CountryInfo("BW", "Botsuana", "África", "🇧🇼"),
        CountryInfo("BY", "Bielorrusia", "Europa", "🇧🇾"),
        CountryInfo("CD", "RD del Congo", "África", "🇨🇩"),
        CountryInfo("CF", "Rep. Centroafricana", "África", "🇨🇫"),
        CountryInfo("CG", "Rep. del Congo", "África", "🇨🇬"),
        CountryInfo("CI", "Costa de Marfil", "África", "🇨🇮"),
        CountryInfo("CM", "Camerún", "África", "🇨🇲"),
        CountryInfo("CV", "Cabo Verde", "África", "🇨🇻"),
        CountryInfo("CY", "Chipre", "Europa", "🇨🇾"),
        CountryInfo("DJ", "Yibuti", "África", "🇩🇯"),
        CountryInfo("DZ", "Argelia", "África", "🇩🇿"),
        CountryInfo("ER", "Eritrea", "África", "🇪🇷"),
        CountryInfo("ET", "Etiopía", "África", "🇪🇹"),
        CountryInfo("FJ", "Fiyi", "Oceanía", "🇫🇯"),
        CountryInfo("GA", "Gabón", "África", "🇬🇦"),
        CountryInfo("GE", "Georgia", "Europa/Asia", "🇬🇪", true),
        CountryInfo("GH", "Ghana", "África", "🇬🇭"),
        CountryInfo("GM", "Gambia", "África", "🇬🇲"),
        CountryInfo("GN", "Guinea", "África", "🇬🇳"),
        CountryInfo("GQ", "Guinea Ecuatorial", "África", "🇬🇶"),
        CountryInfo("IQ", "Irak", "Asia", "🇮🇶"),
        CountryInfo("IR", "Irán", "Asia", "🇮🇷"),
        CountryInfo("IS", "Islandia", "Europa", "🇮🇸"),
        CountryInfo("JM", "Jamaica", "América", "🇯🇲"),
        CountryInfo("JO", "Jordania", "Asia", "🇯🇴"),
        CountryInfo("KG", "Kirguistán", "Asia", "🇰🇬"),
        CountryInfo("KH", "Camboya", "Asia", "🇰🇭"),
        CountryInfo("KW", "Kuwait", "Asia", "🇰🇼"),
        CountryInfo("KY", "Islas Caimán", "América", "🇰🇾"),
        CountryInfo("LA", "Laos", "Asia", "🇱🇦"),
        CountryInfo("LB", "Líbano", "Asia", "🇱🇧"),
        CountryInfo("LI", "Liechtenstein", "Europa", "🇱🇮", true),
        CountryInfo("LK", "Sri Lanka", "Asia", "🇱🇰"),
        CountryInfo("LR", "Liberia", "África", "🇱🇷"),
        CountryInfo("LS", "Lesoto", "África", "🇱🇸"),
        CountryInfo("LU", "Luxemburgo", "Europa", "🇱🇺"),
        CountryInfo("LY", "Libia", "África", "🇱🇾"),
        CountryInfo("MC", "Mónaco", "Europa", "🇲🇨", true),
        CountryInfo("ME", "Montenegro", "Europa", "🇲🇪"),
        CountryInfo("ML", "Malí", "África", "🇲🇱"),
        CountryInfo("MN", "Mongolia", "Asia", "🇲🇳", true),
        CountryInfo("MR", "Mauritania", "África", "🇲🇷"),
        CountryInfo("MT", "Malta", "Europa", "🇲🇹"),
        CountryInfo("MU", "Mauricio", "África", "🇲🇺"),
        CountryInfo("MV", "Maldivas", "Asia", "🇲🇻"),
        CountryInfo("MZ", "Mozambique", "África", "🇲🇿"),
        CountryInfo("NA", "Namibia", "África", "🇳🇦"),
        CountryInfo("NE", "Níger", "África", "🇳🇪"),
        CountryInfo("NP", "Nepal", "Asia", "🇳🇵"),
        CountryInfo("OM", "Omán", "Asia", "🇴🇲"),
        CountryInfo("PG", "Papúa Nueva Guinea", "Oceanía", "🇵🇬"),
        CountryInfo("PS", "Palestina", "Asia", "🇵🇸"),
        CountryInfo("QA", "Catar", "Asia", "🇶🇦"),
        CountryInfo("RE", "Reunión", "África", "🇷🇪"),
        CountryInfo("RW", "Ruanda", "África", "🇷🇼"),
        CountryInfo("SC", "Seychelles", "África", "🇸🇨"),
        CountryInfo("SD", "Sudán", "África", "🇸🇩"),
        CountryInfo("SI", "Eslovenia", "Europa", "🇸🇮"),
        CountryInfo("SL", "Sierra Leona", "África", "🇸🇱"),
        CountryInfo("SM", "San Marino", "Europa", "🇸🇲"),
        CountryInfo("SN", "Senegal", "África", "🇸🇳"),
        CountryInfo("SO", "Somalia", "África", "🇸🇴"),
        CountryInfo("SS", "Sudán del Sur", "África", "🇸🇸"),
        CountryInfo("SY", "Siria", "Asia", "🇸🇾"),
        CountryInfo("SZ", "Esuatini", "África", "🇸🇿"),
        CountryInfo("TD", "Chad", "África", "🇹🇩"),
        CountryInfo("TG", "Togo", "África", "🇹🇬"),
        CountryInfo("TJ", "Tayikistán", "Asia", "🇹🇯"),
        CountryInfo("TL", "Timor Oriental", "Asia", "🇹🇱"),
        CountryInfo("TM", "Turkmenistán", "Asia", "🇹🇲"),
        CountryInfo("TN", "Túnez", "África", "🇹🇳"),
        CountryInfo("TZ", "Tanzania", "África", "🇹🇿"),
        CountryInfo("UG", "Uganda", "África", "🇺🇬"),
        CountryInfo("UZ", "Uzbekistán", "Asia", "🇺🇿"),
        CountryInfo("YE", "Yemen", "Asia", "🇾🇪"),
        CountryInfo("ZM", "Zambia", "África", "🇿🇲"),
        CountryInfo("ZW", "Zimbabue", "África", "🇿🇼"),
        CountryInfo("AW", "Aruba", "América", "🇦🇼"),
        CountryInfo("BM", "Bermudas", "América", "🇧🇲"),
        CountryInfo("CW", "Curazao", "América", "🇨🇼"),
        CountryInfo("FO", "Islas Feroe", "Europa", "🇫🇴"),
        CountryInfo("GI", "Gibraltar", "Europa", "🇬🇮"),
        CountryInfo("GL", "Groenlandia", "América", "🇬🇱"),
        CountryInfo("GP", "Guadalupe", "América", "🇬🇵"),
        CountryInfo("GU", "Guam", "Oceanía", "🇬🇺"),
        CountryInfo("IM", "Isla de Man", "Europa", "🇮🇲"),
        CountryInfo("JE", "Jersey", "Europa", "🇯🇪"),
        CountryInfo("MQ", "Martinica", "América", "🇲🇶"),
        CountryInfo("NC", "Nueva Caledonia", "Oceanía", "🇳🇨"),
        CountryInfo("PF", "Polinesia Francesa", "Oceanía", "🇵🇫"),
        CountryInfo("VG", "Islas Vírgenes Brit.", "América", "🇻🇬"),
        CountryInfo("VI", "Islas Vírgenes EE.UU.", "América", "🇻🇮"),
        CountryInfo("XK", "Kosovo", "Europa", "🇽🇰")
    )

    private val byCodeMap: Map<String, CountryInfo> = all.associateBy { it.code.uppercase() }

    fun findByCode(code: String): CountryInfo {
        val up = code.trim().uppercase()
        return byCodeMap[up] ?: CountryInfo(up, up, "Global", codeToFlag(up))
    }

    fun codeToFlag(code: String): String {
        val up = code.trim().uppercase()
        if (up.length != 2 || !up[0].isLetter() || !up[1].isLetter()) return "🌐"
        val first = Character.codePointAt(up, 0) - 0x41 + 0x1F1E6
        val second = Character.codePointAt(up, 1) - 0x41 + 0x1F1E6
        return String(Character.toChars(first)) + String(Character.toChars(second))
    }

    fun regionalNeighbors(code: String): List<String> {
        val up = code.uppercase()
        val info = findByCode(up)
        val specific = when (up) {
            "MO" -> listOf("HK", "TW", "SG", "JP", "CN", "KR")
            "MK", "AL", "XK", "ME", "BA" -> listOf("BG", "RS", "GR", "RO", "DE", "NL")
            "MG", "MW", "MZ", "ZM", "ZW", "TZ", "RW" -> listOf("ZA", "KE", "NG", "EG", "FR", "DE")
            "MY" -> listOf("SG", "ID", "TH", "VN", "JP", "HK")
            "MD" -> listOf("RO", "UA", "BG", "PL", "DE", "NL")
            "MM", "KH", "LA" -> listOf("TH", "SG", "VN", "IN", "ID", "JP")
            "PE", "BO", "EC" -> listOf("BR", "CL", "CO", "AR", "US", "MX")
            "PY", "UY" -> listOf("AR", "BR", "CL", "US")
            "VE", "GY", "SR" -> listOf("CO", "BR", "US", "MX")
            "GT", "HN", "SV", "NI", "CR", "PA", "BZ", "CU", "DO", "HT", "JM" -> listOf("MX", "US", "CO", "BR")
            "NO" -> listOf("SE", "FI", "DK", "NL", "DE", "GB")
            else -> emptyList()
        }
        val byContinent = when {
            info.continent.contains("América") -> listOf("US", "BR", "CA", "MX", "AR", "CL", "CO")
            info.continent.contains("Europa") -> listOf("DE", "NL", "FR", "GB", "PL", "SE", "RO", "RU", "UA")
            info.continent.contains("Asia") -> listOf("SG", "JP", "HK", "ID", "IN", "KR", "TH", "VN", "TW", "BD")
            info.continent.contains("África") -> listOf("ZA", "EG", "NG", "KE", "CM", "MA", "FR", "DE")
            info.continent.contains("Oceanía") -> listOf("AU", "SG", "JP", "US", "ID")
            else -> listOf("US", "DE", "SG", "JP", "NL", "GB", "FR", "BR", "ID")
        }
        return (specific + byContinent + listOf("US", "DE", "SG", "NL", "JP", "GB", "FR", "BR", "ID", "IN"))
            .filter { it != up }
            .distinct()
    }
}
