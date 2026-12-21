<?xml version="1.0" encoding="UTF-8"?>
<!-- Resumen en texto plano (ASCII) que `mvnw verify` imprime en la consola. Igual en ambos servicios. -->
<xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform">

    <xsl:output method="text" encoding="US-ASCII"/>

    <!-- minimum: casos de uso · serviceMinimum: todo el servicio · package: paquete de los casos de uso -->
    <xsl:param name="minimum" select="'0.90'"/>
    <xsl:param name="serviceMinimum" select="'0.80'"/>
    <xsl:param name="package" select="'com/microservice/product/application/usecase'"/>

    <xsl:variable name="min" select="number($minimum)"/>
    <xsl:variable name="smin" select="number($serviceMinimum)"/>
    <xsl:variable name="pkg" select="/report/package[@name = $package]"/>
    <xsl:variable name="failures"
                  select="count($pkg/counter[(@type = 'LINE' or @type = 'INSTRUCTION' or @type = 'BRANCH')
                          and (@covered div (@covered + @missed)) &lt; $min])
                          + count(/report/counter[(@type = 'LINE' or @type = 'INSTRUCTION' or @type = 'BRANCH')
                          and (@covered div (@covered + @missed)) &lt; $smin])"/>

    <xsl:template match="/">
        <xsl:text>------------------------------------------------------------&#10;</xsl:text>
        <xsl:text> COBERTURA DE </xsl:text><xsl:value-of select="/report/@name"/><xsl:text>&#10;</xsl:text>
        <xsl:text> Todo el servicio (minimo </xsl:text><xsl:value-of select="format-number($smin, '0%')"/><xsl:text>)&#10;</xsl:text>
        <xsl:call-template name="counters"><xsl:with-param name="scope" select="/report"/><xsl:with-param name="m" select="$smin"/></xsl:call-template>
        <xsl:text> Casos de uso (minimo </xsl:text><xsl:value-of select="format-number($min, '0%')"/><xsl:text>)&#10;</xsl:text>
        <xsl:call-template name="counters"><xsl:with-param name="scope" select="$pkg"/><xsl:with-param name="m" select="$min"/></xsl:call-template>
        <xsl:text> Resultado: </xsl:text>
        <xsl:choose>
            <xsl:when test="$pkg and $failures = 0">CUMPLE</xsl:when>
            <xsl:otherwise>NO CUMPLE</xsl:otherwise>
        </xsl:choose>
        <xsl:text>&#10; Detalle: target/site/jacoco/cumplimiento-cobertura.html&#10;</xsl:text>
        <xsl:text>------------------------------------------------------------</xsl:text>
    </xsl:template>

    <xsl:template name="counters">
        <xsl:param name="scope"/>
        <xsl:param name="m"/>
        <xsl:call-template name="line"><xsl:with-param name="label" select="'Lineas        '"/><xsl:with-param name="c" select="$scope/counter[@type = 'LINE']"/><xsl:with-param name="m" select="$m"/></xsl:call-template>
        <xsl:call-template name="line"><xsl:with-param name="label" select="'Instrucciones '"/><xsl:with-param name="c" select="$scope/counter[@type = 'INSTRUCTION']"/><xsl:with-param name="m" select="$m"/></xsl:call-template>
        <xsl:call-template name="line"><xsl:with-param name="label" select="'Ramas         '"/><xsl:with-param name="c" select="$scope/counter[@type = 'BRANCH']"/><xsl:with-param name="m" select="$m"/></xsl:call-template>
    </xsl:template>

    <xsl:template name="line">
        <xsl:param name="label"/>
        <xsl:param name="c"/>
        <xsl:param name="m"/>
        <xsl:text>   </xsl:text><xsl:value-of select="$label"/>
        <xsl:choose>
            <xsl:when test="$c">
                <xsl:variable name="r" select="$c/@covered div ($c/@covered + $c/@missed)"/>
                <xsl:value-of select="format-number($r, '0.0%')"/>
                <xsl:text>  (</xsl:text><xsl:value-of select="$c/@covered"/><xsl:text>/</xsl:text>
                <xsl:value-of select="$c/@covered + $c/@missed"/><xsl:text>)  </xsl:text>
                <xsl:choose>
                    <xsl:when test="$r &gt;= $m">OK</xsl:when>
                    <xsl:otherwise>BAJO EL MINIMO</xsl:otherwise>
                </xsl:choose>
            </xsl:when>
            <xsl:otherwise>n/a</xsl:otherwise>
        </xsl:choose>
        <xsl:text>&#10;</xsl:text>
    </xsl:template>
</xsl:stylesheet>
