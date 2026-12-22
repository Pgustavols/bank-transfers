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
    return 'Nao foi possivel falar com a API. Ela esta rodando?';
  }
  const problem = http?.error as ProblemDetail | null;
  if (problem && typeof problem === 'object' && problem.detail) {
    const status = problem.status ?? http.status;
    const title = problem.title ?? 'Erro';
    return `${status} ${title}: ${problem.detail}`;
  }
  if (typeof http?.error === 'string' && http.error.trim()) {
    return `${http.status}: ${http.error}`;
  }
  return http?.message ?? 'Erro inesperado';
}
