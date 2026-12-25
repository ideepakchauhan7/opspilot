export function Status({ value }) {

  return (
    <span className={
      `status status-${String(value).toLowerCase()}`
    }>
      {value || 'UNKNOWN'}
    </span>
  )
}

export function Feedback({ resource }) {

  return (
    <>
      {resource.loading && <p>Loading...</p>}

      {resource.error && (
        <div className="error">
          {resource.error}
        </div>
      )}
    </>
  )
}

export function Pagination({ data, page, setPage }) {

  return (
    <div className="pagination">

      <button
        disabled={page === 0}
        onClick={() => setPage(page - 1)}
      >
        Previous
      </button>

      <span>
        Page {page + 1} of {Math.max(1, data?.totalPages || 1)}
      </span>

      <button
        disabled={
          !data || page + 1 >= data.totalPages
        }
        onClick={() => setPage(page + 1)}
      >
        Next
      </button>

    </div>
  )
}
