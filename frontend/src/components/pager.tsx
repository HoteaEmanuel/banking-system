import { ChevronLeft, ChevronRight } from 'lucide-react'
import { Button } from '@/components/ui/button'

/** Prev/next controls for a Spring page (`page.number` is zero-based). */
export function Pager({ page, onChange }: { page: { number: number; size: number; totalElements: number; totalPages: number }; onChange: (n: number) => void }) {
  if (page.totalElements === 0) return null
  const from = page.number * page.size + 1
  const to = Math.min(from + page.size - 1, page.totalElements)
  return (
    <div className="mt-4 flex items-center justify-between text-sm">
      <span className="text-muted-foreground">Showing {from}–{to} of {page.totalElements}</span>
      <div className="flex gap-2">
        <Button size="sm" variant="outline" disabled={page.number === 0} onClick={() => onChange(page.number - 1)}><ChevronLeft />Previous</Button>
        <Button size="sm" variant="outline" disabled={page.number + 1 >= page.totalPages} onClick={() => onChange(page.number + 1)}>Next<ChevronRight /></Button>
      </div>
    </div>
  )
}
