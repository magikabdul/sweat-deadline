/** A sweat drop in front of the name, and a bar to the finish line that is almost, but not quite, full: the deadline. */
export function Logo() {
  return (
    <a className="logo" href="#/" aria-label="sweat-deadline, strona główna">
      <span className="logo__name">
        <svg className="logo__drop" viewBox="0 0 48 48" width="26" height="26" aria-hidden="true">
          <path d="M24 4C24 4 10 20 10 31a14 14 0 0 0 28 0C38 20 24 4 24 4Z" />
        </svg>
        <span className="logo__sweat">sweat</span>
        <span className="logo__deadline">deadline</span>
      </span>
      <span className="logo__bar" aria-hidden="true" />
    </a>
  )
}

