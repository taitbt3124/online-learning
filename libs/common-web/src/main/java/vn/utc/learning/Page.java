package vn.utc.learning;

import java.util.List;

/** One page of results. */
public record Page<T>(List<T> items, int page, int size, long total) {
    /** Validated paging input: page from 0, size from 1 to 100. */
    public record Request(int page, int size) {
        public Request {
            ApiSupport.require(page >= 0 && size >= 1 && size <= 100, "Trang phải từ 0, kích thước trang từ 1 đến 100");
        }
        public long offset() { return (long) page * size; }
        public <T> Page<T> of(List<T> items, long total) { return new Page<>(items, page, size, total); }
    }
}
