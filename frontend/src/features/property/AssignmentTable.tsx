import { Chip, Table, TableBody, TableCell, TableHead, TableRow, Typography } from '@mui/material';
import { CONDITION, formatDate, returnSummary, type Assignment } from './types';

/** Loans of property: for one item (shows who had it) or one person (shows what they had). */
export function AssignmentTable({ rows, show }: { rows: Assignment[]; show: 'staff' | 'item' }) {
  return (
    <Table size="small">
      <TableHead>
        <TableRow>
          <TableCell>{show === 'staff' ? 'Staff member' : 'Item'}</TableCell>
          <TableCell>Issued</TableCell>
          <TableCell>Expected back</TableCell>
          <TableCell>Returned</TableCell>
        </TableRow>
      </TableHead>
      <TableBody>
        {rows.map((a) => (
          <TableRow key={a.id}>
            <TableCell>
              {show === 'staff' ? `${a.staffName} (${a.staffNumber})` : `${a.itemName} · ${a.tagNumber}`}
              {a.issueNotes && <Typography variant="caption" display="block" color="text.secondary">{a.issueNotes}</Typography>}
            </TableCell>
            <TableCell>
              {formatDate(a.issuedOn)}
              <Typography variant="caption" display="block" color="text.secondary">
                {CONDITION[a.conditionOut]} · by {a.issuedBy}
              </Typography>
            </TableCell>
            <TableCell>{formatDate(a.expectedReturnOn) || '—'}</TableCell>
            <TableCell>
              {a.returnedOn
                ? returnSummary(a)
                : <Chip size="small" label={a.overdue ? 'Overdue' : 'Still held'} color={a.overdue ? 'error' : 'info'} />}
              {a.returnNotes && <Typography variant="caption" display="block" color="text.secondary">{a.returnNotes}</Typography>}
              {a.receivedBy && <Typography variant="caption" display="block" color="text.secondary">Received by {a.receivedBy}</Typography>}
            </TableCell>
          </TableRow>
        ))}
      </TableBody>
    </Table>
  );
}
