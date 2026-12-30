import { useEffect, useRef } from 'react';
import { useLocation } from 'react-router';

/** The one h1 of a page. Gets the focus after a change of page, because no browser announces that by itself. */
export function PageHeading({
  children,
  takeFocus = false,
}: {
  children: string;
  /** The content was replaced without a change of page. */
  takeFocus?: boolean;
}) {
  const heading = useRef<HTMLHeadingElement>(null);
  // "default" is the page with which the application was opened. There the browser does its usual work.
  const isFirstPage = useLocation().key === 'default';
  useEffect(() => {
    if (takeFocus || !isFirstPage) heading.current?.focus();
  }, [takeFocus, isFirstPage]);
  return (
    <h1 ref={heading} tabIndex={-1} className="text-h1">
      {children}
    </h1>
  );
}
