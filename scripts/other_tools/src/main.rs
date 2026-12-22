use std::io::{BufRead, Write};
fn main() {
    let which = std::env::args().nth(1).unwrap();
    let out = std::io::stdout(); let mut out = std::io::BufWriter::new(out.lock());
    let tk = khmer_tokenizer_core::KhmerTokenizer::with_default_dict();
    for l in std::io::stdin().lock().lines() {
        let l = l.unwrap();
        let t: Vec<String> = if which == "charabia" {
            use charabia::Tokenize; l.as_str().tokenize().filter(|t| t.is_word()).map(|t| t.lemma().to_string()).collect()
        } else { tk.segment(&l).into_iter().map(|t| t.to_string()).collect() };
        writeln!(out, "{}", t.join("\t")).unwrap();
    }
}
