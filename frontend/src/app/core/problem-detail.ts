import { HttpErrorResponse } from '@angular/common/http';

/** Formato RFC 7807 devolvido pelos servicos nos erros. */
export interface ProblemDetail {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  instance?: string;
}

/**
 * Extrai title/detail do ProblemDetail para mostrar ao usuario, em vez do
 * "Http failure response for ..." do Angular.
 */
export function describeError(error: unknown): string {
  const http = error as HttpErrorResponse;
  if (http?.status === 0) {
    return 'Não foi possível falar com a API. Ela está rodando?';
  }
  const problem = http?.error as ProblemDetail | null;
  if (problem && typeof problem === 'object' && (problem.detail || problem.title)) {
    const status = problem.status ?? http?.status;
    const title = problem.title ?? 'Erro';
    const prefix = status !== undefined ? `${status} ${title}` : title;
    return problem.detail ? `${prefix}: ${problem.detail}` : prefix;
  }
  if (typeof http?.error === 'string' && http.error.trim()) {
    return http?.status !== undefined ? `${http.status}: ${http.error}` : http.error;
  }
  return http?.message ?? 'Erro inesperado';
}
