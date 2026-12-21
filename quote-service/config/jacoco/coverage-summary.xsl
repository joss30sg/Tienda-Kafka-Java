<?xml version="1.0" encoding="UTF-8"?>
<!--
  Genera target/site/jacoco/cumplimiento-cobertura.html a partir de jacoco.xml.
  Muestra la cobertura real frente a los dos mínimos que exige `mvnw verify`:
  todo el servicio (jacoco.minimum) y la capa de casos de uso (jacoco.service.minimum).
  La misma plantilla se usa en product-service y quote-service (ver maven-antrun-plugin en pom.xml).
-->
<xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform">

    <xsl:output method="html" encoding="UTF-8" indent="yes" doctype-system="about:legacy-compat"/>

    <!-- minimum: casos de uso · serviceMinimum: todo el servicio · package: paquete de los casos de uso -->
    <xsl:param name="minimum" select="'0.90'"/>
    <xsl:param name="serviceMinimum" select="'0.80'"/>
    <xsl:param name="package" select="'com/microservice/product/application/usecase'"/>
    <xsl:param name="generated" select="''"/>

    <xsl:variable name="min" select="number($minimum)"/>
    <xsl:variable name="smin" select="number($serviceMinimum)"/>
    <xsl:variable name="pkg" select="/report/package[@name = $package]"/>
    <xsl:variable name="pkgName" select="translate($package, '/', '.')"/>
    <xsl:variable name="checked" select="$pkg/counter[@type = 'LINE' or @type = 'INSTRUCTION' or @type = 'BRANCH']"/>
    <xsl:variable name="serviceChecked"
                  select="/report/counter[@type = 'LINE' or @type = 'INSTRUCTION' or @type = 'BRANCH']"/>
    <xsl:variable name="failures"
                  select="count($checked[(@covered div (@covered + @missed)) &lt; $min])
                          + count($serviceChecked[(@covered div (@covered + @missed)) &lt; $smin])"/>
    <xsl:variable name="passes" select="boolean($pkg) and $failures = 0"/>

    <xsl:template match="/">
        <html lang="es">
            <head>
                <meta charset="UTF-8"/>
                <meta name="viewport" content="width=device-width, initial-scale=1"/>
                <title>Cumplimiento de cobertura · <xsl:value-of select="/report/@name"/></title>
                <style>
                    :root { --bg:#f7f7f5; --card:#ffffff; --text:#1f2328; --muted:#5d6670; --line:#e4e4e0;
                            --ok:#1a7f37; --ok-bg:#dafbe1; --bad:#b42318; --bad-bg:#fee4e2; --bar:#e4e4e0; }
                    @media (prefers-color-scheme: dark) {
                        :root { --bg:#111315; --card:#1a1d20; --text:#e6e6e3; --muted:#9aa3ab; --line:#2c3136;
                                --ok:#4ac26b; --ok-bg:#12301c; --bad:#ff7b72; --bad-bg:#3a1513; --bar:#2c3136; }
                    }
                    * { box-sizing: border-box; }
                    body { margin:0; background:var(--bg); color:var(--text);
                           font:15px/1.5 system-ui, -apple-system, "Segoe UI", Roboto, sans-serif; }
                    main { max-width: 960px; margin: 0 auto; padding: 32px 16px 48px; }
                    h1 { font-size: 24px; margin: 0 0 4px; }
                    h2 { font-size: 17px; margin: 32px 0 12px; }
                    p.sub { color: var(--muted); margin: 0 0 24px; }
                    .verdict { display:flex; flex-wrap:wrap; gap:16px; align-items:center; padding:20px 24px;
                               border-radius:12px; border:1px solid var(--line); background:var(--card); }
                    .verdict .badge { font-size:20px; font-weight:700; padding:8px 16px; border-radius:999px; }
                    .ok .badge { color:var(--ok); background:var(--ok-bg); }
                    .bad .badge { color:var(--bad); background:var(--bad-bg); }
                    .kpis { display:flex; flex-wrap:wrap; gap:12px; margin-top:16px; }
                    .kpi { flex:1 1 180px; background:var(--card); border:1px solid var(--line); border-radius:12px; padding:16px; }
                    .kpi .label { color:var(--muted); font-size:13px; }
                    .kpi .value { font-size:28px; font-weight:700; font-variant-numeric: tabular-nums; }
                    .table-wrap { overflow-x:auto; background:var(--card); border:1px solid var(--line); border-radius:12px; }
                    table { width:100%; border-collapse:collapse; min-width:560px; }
                    th, td { text-align:left; padding:10px 14px; border-bottom:1px solid var(--line); }
                    th { color:var(--muted); font-weight:600; font-size:13px; }
                    td.num { font-variant-numeric: tabular-nums; }
                    tr:last-child td { border-bottom:none; }
                    .bar { position:relative; height:8px; width:140px; background:var(--bar); border-radius:4px; overflow:hidden; }
                    .bar span { position:absolute; inset:0 auto 0 0; background:var(--ok); }
                    .bar.fail span { background:var(--bad); }
                    .bar i { position:absolute; top:-3px; bottom:-3px; width:2px; background:var(--text); }
                    .st-ok { color:var(--ok); font-weight:600; }
                    .st-bad { color:var(--bad); font-weight:600; }
                    .muted { color:var(--muted); }
                    a { color: inherit; }
                    footer { margin-top:24px; color:var(--muted); font-size:13px; }
                    code { font-family: ui-monospace, Consolas, monospace; font-size: 13px; }
                </style>
            </head>
            <body>
                <main>
                    <h1>Cumplimiento de cobertura · <xsl:value-of select="/report/@name"/></h1>
                    <p class="sub">
                        Todo el servicio: mínimo <strong><xsl:value-of select="format-number($smin, '0%')"/></strong> ·
                        Casos de uso (<code><xsl:value-of select="$pkgName"/></code>): mínimo
                        <strong><xsl:value-of select="format-number($min, '0%')"/></strong> ·
                        En líneas, instrucciones y ramas · Medido con JaCoCo durante <code>mvnw verify</code>
                    </p>

                    <div>
                        <xsl:attribute name="class">
                            <xsl:choose>
                                <xsl:when test="$passes">verdict ok</xsl:when>
                                <xsl:otherwise>verdict bad</xsl:otherwise>
                            </xsl:choose>
                        </xsl:attribute>
                        <span class="badge">
                            <xsl:choose>
                                <xsl:when test="$passes">✅ CUMPLE</xsl:when>
                                <xsl:otherwise>❌ NO CUMPLE</xsl:otherwise>
                            </xsl:choose>
                        </span>
                        <span>
                            <xsl:choose>
                                <xsl:when test="not($pkg)">No se encontró la capa de casos de uso en el reporte.</xsl:when>
                                <xsl:when test="$passes">
                                    El servicio supera el <xsl:value-of select="format-number($smin, '0%')"/> y los casos
                                    de uso el <xsl:value-of select="format-number($min, '0%')"/>, en líneas, instrucciones y ramas.
                                </xsl:when>
                                <xsl:otherwise>
                                    <xsl:value-of select="$failures"/> métrica(s) por debajo del mínimo: el build falla.
                                </xsl:otherwise>
                            </xsl:choose>
                        </span>
                    </div>

                    <div class="kpis">
                        <div class="kpi">
                            <div class="label">Líneas · todo el servicio</div>
                            <div class="value">
                                <xsl:call-template name="pct">
                                    <xsl:with-param name="c" select="/report/counter[@type = 'LINE']"/>
                                </xsl:call-template>
                            </div>
                        </div>
                        <div class="kpi">
                            <div class="label">Ramas · todo el servicio</div>
                            <div class="value">
                                <xsl:call-template name="pct">
                                    <xsl:with-param name="c" select="/report/counter[@type = 'BRANCH']"/>
                                </xsl:call-template>
                            </div>
                        </div>
                        <div class="kpi">
                            <div class="label">Casos de uso medidos</div>
                            <div class="value"><xsl:value-of select="count($pkg/class)"/></div>
                        </div>
                    </div>

                    <xsl:call-template name="metrics-table">
                        <xsl:with-param name="title" select="'Todo el servicio'"/>
                        <xsl:with-param name="scope" select="/report"/>
                        <xsl:with-param name="m" select="$smin"/>
                    </xsl:call-template>
                    <xsl:call-template name="metrics-table">
                        <xsl:with-param name="title" select="'Capa de casos de uso'"/>
                        <xsl:with-param name="scope" select="$pkg"/>
                        <xsl:with-param name="m" select="$min"/>
                    </xsl:call-template>

                    <h2>Cobertura por caso de uso</h2>
                    <div class="table-wrap">
                        <table>
                            <thead>
                                <tr><th>Caso de uso</th><th>Líneas cubiertas</th><th>Cobertura de líneas</th><th></th><th>Estado</th></tr>
                            </thead>
                            <tbody>
                                <xsl:for-each select="$pkg/class">
                                    <xsl:sort select="@sourcefilename"/>
                                    <xsl:variable name="c" select="counter[@type = 'LINE']"/>
                                    <xsl:variable name="r" select="$c/@covered div ($c/@covered + $c/@missed)"/>
                                    <tr>
                                        <td><code><xsl:value-of select="substring-before(@sourcefilename, '.java')"/></code></td>
                                        <td class="num"><xsl:value-of select="$c/@covered"/> / <xsl:value-of select="$c/@covered + $c/@missed"/></td>
                                        <td class="num"><xsl:value-of select="format-number($r, '0.0%')"/></td>
                                        <td>
                                            <xsl:call-template name="bar">
                                                <xsl:with-param name="r" select="$r"/>
                                                <xsl:with-param name="m" select="$min"/>
                                            </xsl:call-template>
                                        </td>
                                        <td>
                                            <xsl:choose>
                                                <xsl:when test="$r &gt;= $min"><span class="st-ok">✅ Cumple</span></xsl:when>
                                                <xsl:otherwise><span class="st-bad">❌ Bajo el mínimo</span></xsl:otherwise>
                                            </xsl:choose>
                                        </td>
                                    </tr>
                                </xsl:for-each>
                            </tbody>
                        </table>
                    </div>

                    <footer>
                        <a href="index.html">Ver reporte JaCoCo completo</a> ·
                        <a href="{$pkgName}/index.html">Ver detalle de los casos de uso</a>
                        <br/>
                        La línea vertical de cada barra marca el mínimo que corresponde. Los umbrales se configuran
                        en <code>jacoco.minimum</code> y <code>jacoco.service.minimum</code> (pom.xml).
                        <xsl:if test="$generated != ''"> · Generado: <xsl:value-of select="$generated"/></xsl:if>
                    </footer>
                </main>
            </body>
        </html>
    </xsl:template>

    <!-- Tabla con líneas, instrucciones y ramas de un ámbito (todo el servicio o un paquete) -->
    <xsl:template name="metrics-table">
        <xsl:param name="title"/>
        <xsl:param name="scope"/>
        <xsl:param name="m"/>
        <h2><xsl:value-of select="$title"/></h2>
        <div class="table-wrap">
            <table>
                <thead>
                    <tr><th>Métrica</th><th>Cubierto / Total</th><th>Cobertura</th><th></th><th>Mínimo</th><th>Estado</th></tr>
                </thead>
                <tbody>
                    <xsl:call-template name="metric-row">
                        <xsl:with-param name="label" select="'Líneas'"/>
                        <xsl:with-param name="c" select="$scope/counter[@type = 'LINE']"/>
                        <xsl:with-param name="m" select="$m"/>
                    </xsl:call-template>
                    <xsl:call-template name="metric-row">
                        <xsl:with-param name="label" select="'Instrucciones'"/>
                        <xsl:with-param name="c" select="$scope/counter[@type = 'INSTRUCTION']"/>
                        <xsl:with-param name="m" select="$m"/>
                    </xsl:call-template>
                    <xsl:call-template name="metric-row">
                        <xsl:with-param name="label" select="'Ramas'"/>
                        <xsl:with-param name="c" select="$scope/counter[@type = 'BRANCH']"/>
                        <xsl:with-param name="m" select="$m"/>
                    </xsl:call-template>
                </tbody>
            </table>
        </div>
    </xsl:template>

    <!-- Fila de una métrica frente a su mínimo -->
    <xsl:template name="metric-row">
        <xsl:param name="label"/>
        <xsl:param name="c"/>
        <xsl:param name="m"/>
        <tr>
            <td><xsl:value-of select="$label"/></td>
            <xsl:choose>
                <xsl:when test="$c">
                    <xsl:variable name="r" select="$c/@covered div ($c/@covered + $c/@missed)"/>
                    <td class="num"><xsl:value-of select="$c/@covered"/> / <xsl:value-of select="$c/@covered + $c/@missed"/></td>
                    <td class="num"><strong><xsl:value-of select="format-number($r, '0.0%')"/></strong></td>
                    <td>
                        <xsl:call-template name="bar">
                            <xsl:with-param name="r" select="$r"/>
                            <xsl:with-param name="m" select="$m"/>
                        </xsl:call-template>
                    </td>
                    <td class="num"><xsl:value-of select="format-number($m, '0%')"/></td>
                    <td>
                        <xsl:choose>
                            <xsl:when test="$r &gt;= $m"><span class="st-ok">✅ Cumple</span></xsl:when>
                            <xsl:otherwise><span class="st-bad">❌ No cumple</span></xsl:otherwise>
                        </xsl:choose>
                    </td>
                </xsl:when>
                <xsl:otherwise>
                    <td class="muted">—</td><td class="muted">n/a</td><td></td>
                    <td class="num"><xsl:value-of select="format-number($m, '0%')"/></td>
                    <td class="muted">Sin datos</td>
                </xsl:otherwise>
            </xsl:choose>
        </tr>
    </xsl:template>

    <!-- Porcentaje de un contador -->
    <xsl:template name="pct">
        <xsl:param name="c"/>
        <xsl:choose>
            <xsl:when test="$c"><xsl:value-of select="format-number($c/@covered div ($c/@covered + $c/@missed), '0.0%')"/></xsl:when>
            <xsl:otherwise>n/a</xsl:otherwise>
        </xsl:choose>
    </xsl:template>

    <!-- Barra de progreso con marca del mínimo -->
    <xsl:template name="bar">
        <xsl:param name="r"/>
        <xsl:param name="m"/>
        <div>
            <xsl:attribute name="class">
                <xsl:choose>
                    <xsl:when test="$r &gt;= $m">bar</xsl:when>
                    <xsl:otherwise>bar fail</xsl:otherwise>
                </xsl:choose>
            </xsl:attribute>
            <span style="width:{format-number($r * 100, '0.0')}%"></span>
            <i style="left:{format-number($m * 100, '0.0')}%"></i>
        </div>
    </xsl:template>
</xsl:stylesheet>
