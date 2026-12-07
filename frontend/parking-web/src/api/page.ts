/** One page of a list from parking-service (Spring Data, serialized "via DTO"). */
export interface Page<T> {
  content: T[]
  page: {
    size: number
    /** Starts at 0. */
    number: number
    totalElements: number
    totalPages: number
  }
}
