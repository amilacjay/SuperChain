{{/*
Expand the name of the chart.
*/}}
{{- define "superchain.name" -}}
{{- default .Chart.Name .Values.nameOverride | trunc 63 | trimSuffix "-" }}
{{- end }}

{{/*
Create a default fully qualified app name.
*/}}
{{- define "superchain.fullname" -}}
{{- if .Values.fullnameOverride }}
{{- .Values.fullnameOverride | trunc 63 | trimSuffix "-" }}
{{- else }}
{{- $name := default .Chart.Name .Values.nameOverride }}
{{- if contains $name .Release.Name }}
{{- .Release.Name | trunc 63 | trimSuffix "-" }}
{{- else }}
{{- printf "%s-%s" .Release.Name $name | trunc 63 | trimSuffix "-" }}
{{- end }}
{{- end }}
{{- end }}

{{/*
Create chart label.
*/}}
{{- define "superchain.chart" -}}
{{- printf "%s-%s" .Chart.Name .Chart.Version | replace "+" "_" | trunc 63 | trimSuffix "-" }}
{{- end }}

{{/*
Common labels applied to all resources.
*/}}
{{- define "superchain.labels" -}}
helm.sh/chart: {{ include "superchain.chart" . }}
{{ include "superchain.selectorLabels" . }}
{{- if .Chart.AppVersion }}
app.kubernetes.io/version: {{ .Chart.AppVersion | quote }}
{{- end }}
app.kubernetes.io/managed-by: {{ .Release.Service }}
{{- end }}

{{/*
Selector labels — used in matchLabels and Service selectors.
*/}}
{{- define "superchain.selectorLabels" -}}
app.kubernetes.io/name: {{ include "superchain.name" . }}
app.kubernetes.io/instance: {{ .Release.Name }}
{{- end }}

{{/*
Service-specific labels. Call with a dict: (dict "root" . "service" "order-service").
*/}}
{{- define "superchain.serviceLabels" -}}
{{ include "superchain.labels" .root }}
app.kubernetes.io/component: {{ .service }}
{{- end }}

{{/*
Service-specific selector labels.
*/}}
{{- define "superchain.serviceSelectorLabels" -}}
{{ include "superchain.selectorLabels" .root }}
app.kubernetes.io/component: {{ .service }}
{{- end }}

{{/*
Namespace helper.
*/}}
{{- define "superchain.namespace" -}}
{{- default "superchain" .Values.namespace }}
{{- end }}
