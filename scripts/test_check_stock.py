"""离线验证 check-stock.sh 的明细核账查询，无需启动 MySQL。"""
import sqlite3
import unittest
from pathlib import Path


class OrderLineAuditTest(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(":memory:")
        self.addCleanup(self.db.close)
        self.db.executescript("""
            CREATE TABLE customer_order_0 (bucket_id, order_id, sale_id);
            CREATE TABLE order_line_0 (bucket_id, order_id, item_code);
            INSERT INTO customer_order_0 VALUES (0, 'other', 99);
            INSERT INTO order_line_0 VALUES (2, 'a', 'other-bucket');
        """)

        # 直接执行脚本里的查询，只去掉 MySQL 变量赋值并绑定表后缀和场次。
        script = Path(__file__).with_name("check-stock.sh").read_text(encoding="utf-8")
        query, = (part for part in script.split(";") if "INTO @lines" in part)
        self.query = query.replace("INTO @lines, @bad_lines", "").replace("$t", "0")

    def test_line_counts(self):
        for counts, bad in [((), 0), ((2, 2), 0), ((1, 3), 2), ((0, 4), 2), ((2, 0), 1)]:
            with self.subTest(counts=counts):
                self.db.execute("DELETE FROM customer_order_0 WHERE sale_id=42")
                self.db.execute("DELETE FROM order_line_0 WHERE bucket_id=0")
                for order, count in zip(("a", "b"), counts):
                    self.db.execute("INSERT INTO customer_order_0 VALUES (0, ?, 42)", (order,))
                    self.db.executemany("INSERT INTO order_line_0 VALUES (0, ?, ?)",
                                        [(order, item) for item in range(count)])
                result = self.db.execute(self.query, {"sale": 42}).fetchone()
                self.assertEqual(result, (sum(counts), bad))


if __name__ == "__main__":
    unittest.main()
