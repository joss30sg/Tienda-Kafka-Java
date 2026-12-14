<?xml version="1.0" encoding="UTF-8"?>
<!-- Resumen en texto plano (ASCII) que `mvnw verify` imprime en la consola. -->
<xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform">

    <xsl:output method="text" encoding="US-ASCII"/>

    <xsl:param name="minimum" select="'0.70'"/>
    <xsl:param name="package" select="'com/microservice/product/application/usecase'"/>

    <xsl:variable name="min" select="number($minimum)"/>
    <xsl:variable name="pkg" select="/report/package[@name = $package]"/>
    <xsl:variable name="failures"
                  select="count($pkg/counter[(@type = 'LINE' or @type = 'INSTRUCTION' or @type = 'BRANCH')
                          and (@covered div (@covered + @missed)) &lt; $min])"/>

    <xsl:template match="/">
        <xsl:text>------------------------------------------------------------&#10;</xsl:text>
        <xsl:text> COBERTURA CAPA DE SERVICIOS (application.usecase)&#10;</xsl:text>
        <xsl:text> Minimo exigido: </xsl:text><xsl:value-of select="format-number($min, '0%')"/><xsl:text>&#10;</xsl:text>
        <xsl:call-template name="line"><xsl:with-param name="label" select="'Lineas        '"/><xsl:with-param name="c" select="$pkg/counter[@type = 'LINE']"/></xsl:call-template>
        <xsl:call-template name="line"><xsl:with-param name="label" select="'Instrucciones '"/><xsl:with-param name="c" select="$pkg/counter[@type = 'INSTRUCTION']"/></xsl:call-template>
        <xsl:call-template name="line"><xsl:with-param name="label" select="'Ramas         '"/><xsl:with-param name="c" select="$pkg/counter[@type = 'BRANCH']"/></xsl:call-template>
        <xsl:text> Resultado: </xsl:text>
        <xsl:choose>
            <xsl:when test="$pkg and $failures = 0">CUMPLE</xsl:when>
            <xsl:otherwise>NO CUMPLE</xsl:otherwise>
        </xsl:choose>
        <xsl:text>&#10; Detalle: target/site/jacoco/cumplimiento-cobertura.html&#10;</xsl:text>
        <xsl:text>------------------------------------------------------------</xsl:text>
    </xsl:template>

    <xsl:template name="line">
        <xsl:param name="label"/>
        <xsl:param name="c"/>
        <xsl:text>   </xsl:text><xsl:value-of select="$label"/>
        <xsl:choose>
            <xsl:when test="$c">
                <xsl:variable name="r" select="$c/@covered div ($c/@covered + $c/@missed)"/>
                <xsl:value-of select="format-number($r, '0.0%')"/>
                <xsl:text>  (</xsl:text><xsl:value-of select="$c/@covered"/><xsl:text>/</xsl:text>
                <xsl:value-of select="$c/@covered + $c/@missed"/><xsl:text>)  </xsl:text>
                <xsl:choose>
                    <xsl:when test="$r &gt;= $min">OK</xsl:when>
                    <xsl:otherwise>BAJO EL MINIMO</xsl:otherwise>
                </xsl:choose>
            </xsl:when>
            <xsl:otherwise>n/a</xsl:otherwise>
        </xsl:choose>
        <xsl:text>&#10;</xsl:text>
    </xsl:template>
</xsl:stylesheet>
