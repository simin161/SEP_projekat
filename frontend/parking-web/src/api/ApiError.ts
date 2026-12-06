export interface FieldError {
  field: string
  message: string
}

/** RFC 7807 ProblemDetail as sent by parking-service. */
export interface ProblemDetail {
  type?: string
  title?: string
  status?: number
  detail?: string
  instance?: string
  code?: string
  errors?: FieldError[]
}

/** Every failed API call ends up as this error. Status 0 means the server was not reachable. */
export class ApiError extends Error {
  readonly status: number
  readonly code?: string
  readonly detail?: string
  readonly errors?: FieldError[]

  constructor(status: number, problem: ProblemDetail = {}) {
    super(problem.detail ?? problem.title ?? `HTTP ${status}`)
    this.name = 'ApiError'
    this.status = status
    this.code = problem.code
    this.detail = problem.detail
    this.errors = problem.errors
  }
}
