/** "Good morning" / "Good afternoon" / "Good evening" for the given time. */
export function timeOfDayGreeting(now: Date = new Date()): string {
  const h = now.getHours();
  if (h < 12) return 'Good morning';
  if (h < 17) return 'Good afternoon';
  return 'Good evening';
}

export function longDate(now: Date = new Date()): string {
  return now.toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
}

export function roleLabel(roles: string[] | undefined): string {
  const first = (roles ?? [])[0];
  if (!first) return 'Staff';
  return first
    .toLowerCase()
    .split('_')
    .map((w) => (w === 'hod' || w === 'hou' ? w.toUpperCase() : w[0]!.toUpperCase() + w.slice(1)))
    .join(' ');
}
