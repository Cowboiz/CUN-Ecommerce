import { Link, type LinkProps } from 'react-router';

export function TextLink(props: Omit<LinkProps, 'className'>) {
  return <Link {...props} className="font-medium underline underline-offset-4" />;
}
