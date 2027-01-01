import type { CSSProperties } from "react";

export function Skeleton({
  className = "",
  style,
}: {
  className?: string;
  style?: CSSProperties;
}) {
  return <span aria-hidden="true" className={`skeleton block ${className}`} style={style} />;
}

export function HistogramSkeleton({ className = "" }: { className?: string }) {
  const heights = [38, 62, 48, 80, 54, 70, 42, 58, 34, 66, 46, 74];
  return (
    <div aria-hidden="true" className={`flex items-end gap-px px-1.5 pb-1 ${className}`}>
      {heights.map((height, index) => (
        <Skeleton key={index} className="min-w-0 flex-1 rounded-sm" style={{ height: `${height}%` }} />
      ))}
    </div>
  );
}
